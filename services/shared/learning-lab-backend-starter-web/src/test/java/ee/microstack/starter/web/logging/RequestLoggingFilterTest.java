package ee.microstack.starter.web.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.ObjectMapper;

class RequestLoggingFilterTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(RequestLoggingFilter.class);
    private final ListAppender<ILoggingEvent> logEvents = new ListAppender<>();
    private HttpLogDispatcher dispatcher;

    @BeforeEach
    void captureFilterLogs() {
        logEvents.start();
        logger.addAppender(logEvents);
    }

    @AfterEach
    void stopCapturingFilterLogs() {
        if (dispatcher != null) dispatcher.close();
        logger.detachAppender(logEvents);
        logEvents.stop();
    }

    @Test
    void logsRequestAndResponseSeparatelyAfterHandlingWithoutReadingBodyAheadOfHandler()
            throws Exception {
        byte[] requestBody =
                "{\"role\":\"USER\",\"password\":\"do-not-log\"}".getBytes(StandardCharsets.UTF_8);
        byte[] responseBody =
                "{\"subject\":\"private-subject\",\"role\":\"USER\"}"
                        .getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setRequestURI("/api/token");
        request.setContentType("application/json");
        request.setContent(requestBody);
        request.addParameter("source", "test");
        request.addHeader("Authorization", "Bearer request-secret");

        MockHttpServletResponse response = new MockHttpServletResponse();
        RequestLoggingFilter filter = newFilter(1024);

        filter.doFilter(
                request,
                response,
                (wrappedRequest, wrappedResponse) -> {
                    assertThat(logEvents.list)
                            .allSatisfy(
                                    event ->
                                            assertThat(event.getFormattedMessage())
                                                    .contains("HTTP request started"));

                    assertThat(wrappedRequest.getInputStream().readAllBytes())
                            .isEqualTo(requestBody);
                    ((HttpServletRequest) wrappedRequest)
                            .setAttribute(
                                    HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE,
                                    Map.of("resourceId", "sensitive-path-id"));
                    wrappedResponse.setContentType("application/json");
                    ((HttpServletResponse) wrappedResponse)
                            .setHeader("Set-Cookie", "session=response-secret");
                    wrappedResponse.getOutputStream().write(responseBody);
                });

        awaitLogs();
        assertThat(logEvents.list).hasSize(4);
        List<String> messages =
                logEvents.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(logEvents.list)
                .extracting(ILoggingEvent::getThreadName)
                .containsOnly("http-log-worker");
        assertThat(messages.get(0)).contains("HTTP request started");
        String requestLog =
                messages.stream()
                        .filter(message -> message.contains("HTTP request received"))
                        .findFirst()
                        .orElseThrow();
        String responseLog =
                messages.stream()
                        .filter(message -> message.contains("HTTP response sent"))
                        .findFirst()
                        .orElseThrow();
        assertThat(messages.get(3)).contains("HTTP request ended");
        assertThat(requestLog)
                .contains("HTTP request received")
                .contains("Request headers:")
                .contains("Request body:")
                .doesNotContain("Response headers:", "private-subject");
        assertThat(responseLog)
                .contains("HTTP response sent")
                .contains("Parameters:")
                .contains("resourceId=[REDACTED]")
                .contains("Response headers:")
                .contains("Set-Cookie=[REDACTED]")
                .contains("\"subject\" : \"[REDACTED]\"")
                .doesNotContain("Request headers:", "Request body:", "response-secret");
        assertThat(response.getContentAsByteArray()).isEqualTo(responseBody);
        assertThat(logEvents.list)
                .extracting(event -> event.getMDCPropertyMap().get("requestId"))
                .containsOnly(logEvents.list.getFirst().getMDCPropertyMap().get("requestId"));
    }

    @Test
    void logsRouteTemplateInsteadOfRawPath() throws Exception {
        String rawPath = "/api/users/private-user-id";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(rawPath);
        RequestLoggingFilter filter = newFilter(1024);

        filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (wrappedRequest, wrappedResponse) ->
                        wrappedRequest.setAttribute(
                                HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
                                "/api/users/{userId}"));

        awaitLogs();
        String requestLog =
                logEvents.list.stream()
                        .map(ILoggingEvent::getFormattedMessage)
                        .filter(message -> message.contains("HTTP request received"))
                        .findFirst()
                        .orElseThrow();
        assertThat(requestLog)
                .contains("path=/api/users/{userId}")
                .doesNotContain(rawPath, "private-user-id");
    }

    @Test
    void logsMarkerInsteadOfRawPathWhenNoRouteMatches() throws Exception {
        String rawPath = "/api/reset/private-reset-token";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(rawPath);
        RequestLoggingFilter filter = newFilter(1024);

        filter.doFilter(
                request, new MockHttpServletResponse(), (wrappedRequest, wrappedResponse) -> {});

        awaitLogs();
        String requestLog =
                logEvents.list.stream()
                        .map(ILoggingEvent::getFormattedMessage)
                        .filter(message -> message.contains("HTTP request received"))
                        .findFirst()
                        .orElseThrow();
        assertThat(requestLog)
                .contains("path=[unmatched route]")
                .doesNotContain(rawPath, "private-reset-token");
    }

    @Test
    void omitsOversizedRequestBodyFromLogButForwardsItUnchanged() throws Exception {
        byte[] requestBody = "{\"value\":\"long\"}".getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setContentType("application/json");
        request.setContent(requestBody);
        MockHttpServletResponse response = new MockHttpServletResponse();
        RequestLoggingFilter filter = newFilter(8);

        filter.doFilter(
                request,
                response,
                (wrappedRequest, wrappedResponse) ->
                        assertThat(wrappedRequest.getInputStream().readAllBytes())
                                .isEqualTo(requestBody));

        awaitLogs();
        List<String> messages =
                logEvents.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(messages)
                .anySatisfy(
                        message ->
                                assertThat(message)
                                        .contains("HTTP request received")
                                        .contains(
                                                "[omitted: request body exceeded the logging limit]"))
                .anySatisfy(message -> assertThat(message).contains("HTTP response sent"));
    }

    @Test
    void returnsTheSameReaderWhenRequestedMoreThanOnce() throws Exception {
        byte[] requestBody = "{\"value\":\"reader\"}".getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContentType("application/json");
        request.setContent(requestBody);
        MockHttpServletResponse response = new MockHttpServletResponse();
        RequestLoggingFilter filter = newFilter(1024);

        filter.doFilter(
                request,
                response,
                (wrappedRequest, wrappedResponse) -> {
                    var firstReader = wrappedRequest.getReader();
                    assertThat(wrappedRequest.getReader()).isSameAs(firstReader);
                    assertThat(firstReader.readLine())
                            .isEqualTo(new String(requestBody, StandardCharsets.UTF_8));
                });
    }

    @Test
    void logsFormParametersAlreadyReadByTheHandler() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setContentType("application/x-www-form-urlencoded");
        request.addParameter("formField", "body-value");
        RequestLoggingFilter filter = newFilter(1024);

        filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (wrappedRequest, wrappedResponse) ->
                        assertThat(wrappedRequest.getParameterMap()).containsKey("formField"));

        awaitLogs();
        assertThat(
                        logEvents.list.stream()
                                .map(ILoggingEvent::getFormattedMessage)
                                .filter(message -> message.contains("HTTP request received"))
                                .findFirst()
                                .orElseThrow())
                .contains("formField=[body-value]");
    }

    @Test
    void logsAsyncResponseOnlyWhenServletAsyncContextCompletes() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAsyncSupported(true);
        request.setMethod("GET");
        RequestLoggingFilter filter = newFilter(1024);

        filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (wrappedRequest, wrappedResponse) -> {
                    wrappedRequest.startAsync();
                    wrappedResponse.setContentType("application/json");
                    wrappedResponse
                            .getOutputStream()
                            .write("{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
                });

        assertThat(dispatcher.awaitIdle(2, TimeUnit.SECONDS)).isTrue();
        assertThat(logEvents.list).hasSize(2);
        assertThat(logEvents.list.get(1).getFormattedMessage()).contains("HTTP request received");

        request.getAsyncContext().complete();
        awaitLogs();
        assertThat(logEvents.list).hasSize(4);
        assertThat(logEvents.list.get(1).getFormattedMessage()).contains("HTTP request received");
        assertThat(logEvents.list.get(2).getFormattedMessage())
                .contains("HTTP response sent")
                .contains("\"ok\" : true");
        assertThat(logEvents.list.get(3).getFormattedMessage()).contains("HTTP request ended");
    }

    private RequestLoggingFilter newFilter(int maxBodyBytes) {
        dispatcher = new HttpLogDispatcher();
        return new RequestLoggingFilter(
                new ObjectMapper(), dispatcher, maxBodyBytes, 64, 8, 256, 16, true);
    }

    private void awaitLogs() throws InterruptedException {
        assertThat(dispatcher.awaitIdle(2, TimeUnit.SECONDS)).isTrue();
    }
}
