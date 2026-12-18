package ee.microstack.starter.web.logging;

import ee.microstack.starter.web.constants.WebConstants;
import ee.microstack.starter.web.request.RequestContext;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.util.ContentCachingRequestWrapper;
import tools.jackson.databind.ObjectMapper;

@Slf4j
public class RequestLoggingFilter extends OncePerRequestFilter {
    private final HttpLogSanitizer sanitizer;
    private final HttpLogDispatcher dispatcher;
    private final int maxBodyBytes;
    private final boolean readableLocalLog;

    public RequestLoggingFilter(
            ObjectMapper objectMapper,
            HttpLogDispatcher dispatcher,
            int maxBodyBytes,
            int maxFields,
            int maxValuesPerField,
            int maxValueLength,
            int maxNestingDepth,
            boolean readableLocalLog) {
        if (maxBodyBytes < 1) {
            throw new IllegalArgumentException("HTTP log body limit must be positive");
        }
        this.sanitizer =
                new HttpLogSanitizer(
                        objectMapper,
                        maxFields,
                        maxValuesPerField,
                        maxValueLength,
                        maxNestingDepth);
        this.maxBodyBytes = maxBodyBytes;
        this.dispatcher = dispatcher;
        this.readableLocalLog = readableLocalLog;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        long started = System.nanoTime();
        Instant receivedAt = Instant.now();
        String method = request.getMethod();
        String requestId = UUID.randomUUID().toString();
        String previousRequestId = MDC.get(WebConstants.REQUEST_ID_MDC_KEY);
        var cachedRequest = new BoundedContentCachingRequestWrapper(request, maxBodyBytes);
        var cachedResponse = new BoundedContentCaptureResponseWrapper(response, maxBodyBytes);
        cachedRequest.setAttribute(RequestContext.REQUEST_ID_ATTRIBUTE, requestId);
        cachedRequest.setAsyncResponse(cachedResponse);
        cachedResponse.setHeader(RequestContext.REQUEST_ID_HEADER, requestId);
        MDC.put(WebConstants.REQUEST_ID_MDC_KEY, requestId);
        Map<String, String> loggingContext = MDC.getCopyOfContextMap();
        dispatchRequestStarted(requestId, method, receivedAt, loggingContext);
        try {
            filterChain.doFilter(cachedRequest, cachedResponse);
        } finally {
            try {
                RequestLogData requestLog =
                        requestLogData(cachedRequest, requestId, receivedAt, loggingContext);
                dispatchRequestLog(requestLog);
                if (request.isAsyncStarted()) {
                    RequestLogData finalRequestLog = requestLog;
                    long finalStarted = started;
                    try {
                        cachedRequest
                                .getAsyncContext()
                                .addListener(
                                        new AsyncListener() {
                                            @Override
                                            public void onComplete(AsyncEvent event) {
                                                dispatchResponseLog(
                                                        method,
                                                        requestId,
                                                        System.nanoTime() - finalStarted,
                                                        finalRequestLog,
                                                        cachedResponse,
                                                        loggingContext);
                                            }

                                            @Override
                                            public void onTimeout(AsyncEvent event) {}

                                            @Override
                                            public void onError(AsyncEvent event) {}

                                            @Override
                                            public void onStartAsync(AsyncEvent event) {
                                                event.getAsyncContext().addListener(this);
                                            }
                                        });
                    } catch (IllegalStateException completedBeforeListenerRegistration) {
                        dispatchResponseLog(
                                method,
                                requestId,
                                System.nanoTime() - finalStarted,
                                finalRequestLog,
                                cachedResponse,
                                loggingContext);
                    }
                } else {
                    dispatchResponseLog(
                            method,
                            requestId,
                            System.nanoTime() - started,
                            requestLog,
                            cachedResponse,
                            loggingContext);
                }
            } catch (RuntimeException loggingException) {
                log.warn("HTTP exchange details could not be sanitized for logging");
            } finally {
                if (previousRequestId == null) {
                    MDC.remove(WebConstants.REQUEST_ID_MDC_KEY);
                } else {
                    MDC.put(WebConstants.REQUEST_ID_MDC_KEY, previousRequestId);
                }
            }
        }
    }

    private void dispatchRequestStarted(
            String requestId,
            String method,
            Instant receivedAt,
            Map<String, String> loggingContext) {
        dispatcher.submit(
                () ->
                        withLoggingContext(
                                loggingContext,
                                () -> {
                                    if (readableLocalLog) {
                                        log.info(
                                                "HTTP request started at={} method={}",
                                                receivedAt,
                                                method);
                                    } else {
                                        log.atInfo()
                                                .addKeyValue("event.action", "request.started")
                                                .addKeyValue("event.start", receivedAt.toString())
                                                .addKeyValue("http.request.method", method)
                                                .addKeyValue("http.request.id", requestId)
                                                .log("HTTP request started");
                                    }
                                }));
    }

    private RequestLogData requestLogData(
            BoundedContentCachingRequestWrapper request,
            String requestId,
            Instant receivedAt,
            Map<String, String> loggingContext) {
        Map<String, Object> parameters =
                request.observedParameters() == null
                        ? sanitizer.requestParametersAtArrival(request)
                        : sanitizer.requestParameters(request.observedParameters());
        Map<String, Object> headers = sanitizer.requestHeaders(request);
        byte[] capturedBody = request.getContentAsByteArray().clone();
        Object marker = requestBodyMarker(request, capturedBody.length);
        Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String routeTemplate = route instanceof String value ? value : null;
        Map<String, Object> pathParameters = sanitizer.pathParameters(request);
        return new RequestLogData(
                requestId,
                receivedAt,
                request.getMethod(),
                routeTemplate == null ? "[unmatched route]" : routeTemplate,
                parameters,
                headers,
                capturedBody,
                request.bodyTruncated(),
                request.getContentType(),
                marker,
                loggingContext,
                pathParameters,
                routeTemplate);
    }

    private void dispatchRequestLog(RequestLogData data) {
        dispatcher.submit(
                () ->
                        withLoggingContext(
                                data.loggingContext(),
                                () -> {
                                    Object body =
                                            data.preparedBody() != null
                                                    ? data.preparedBody()
                                                    : sanitizer.body(
                                                            data.bodyBytes(),
                                                            data.contentType(),
                                                            data.bodyTruncated(),
                                                            "request");
                                    if (readableLocalLog) {
                                        log.info(
                                                "HTTP request received at={} method={} path={}\n  Parameters: {}\n  Request headers: {}\n  Request body:\n{}",
                                                data.receivedAt(),
                                                data.method(),
                                                data.path(),
                                                data.parameters(),
                                                data.headers(),
                                                sanitizer.prettyBody(body));
                                    } else {
                                        log.atInfo()
                                                .addKeyValue(
                                                        "event.action", "http.request.received")
                                                .addKeyValue(
                                                        "event.start", data.receivedAt().toString())
                                                .addKeyValue("http.request.method", data.method())
                                                .addKeyValue("url.path", data.path())
                                                .addKeyValue("http.request.id", data.requestId())
                                                .addKeyValue(
                                                        "http.request.parameters",
                                                        data.parameters())
                                                .addKeyValue("http.request.headers", data.headers())
                                                .addKeyValue("http.request.body", body)
                                                .log("HTTP request received");
                                    }
                                }));
    }

    private Object requestBodyMarker(BoundedContentCachingRequestWrapper request, int bodyLength) {
        if (request.bodyTruncated()) {
            return "[omitted: request body exceeded the logging limit]";
        }
        long contentLength = request.getContentLengthLong();
        boolean bodyExpected =
                contentLength > 0
                        || request.getHeader("Transfer-Encoding") != null
                        || (contentLength < 0 && request.getContentType() != null);
        if (bodyExpected && contentLength > bodyLength) {
            return "[omitted: request body was not fully consumed by the handler]";
        }
        if (bodyExpected && bodyLength == 0) {
            return "[omitted: request body was not consumed by the handler]";
        }
        return null;
    }

    private void dispatchResponseLog(
            String method,
            String requestId,
            long durationNanos,
            RequestLogData request,
            BoundedContentCaptureResponseWrapper response,
            Map<String, String> loggingContext) {
        byte[] responseBytes = response.capturedBody().clone();
        boolean bodyTruncated = response.bodyTruncated();
        String contentType = response.getContentType();
        int status = response.getStatus();
        Map<String, Object> responseHeaders = sanitizer.responseHeaders(response);
        Map<String, Object> pathParameters = request.pathParameters();
        String route = request.route();
        Instant endedAt = Instant.now();
        dispatcher.submit(
                () ->
                        withLoggingContext(
                                loggingContext,
                                () -> {
                                    Object responseBody =
                                            sanitizer.body(
                                                    responseBytes,
                                                    contentType,
                                                    bodyTruncated,
                                                    "response");
                                    String routeTemplate = route == null ? "unknown" : route;
                                    if (readableLocalLog) {
                                        log.info(
                                                "HTTP response sent method={} route={} status={} durationMs={}\n  Parameters: {}\n  Path parameters: {}\n  Response headers: {}\n  Response body:\n{}",
                                                method,
                                                routeTemplate,
                                                status,
                                                durationNanos / 1_000_000,
                                                request.parameters(),
                                                pathParameters,
                                                responseHeaders,
                                                sanitizer.prettyBody(responseBody));
                                        log.info(
                                                "HTTP request ended at={} method={} status={} durationMs={}",
                                                endedAt,
                                                method,
                                                status,
                                                durationNanos / 1_000_000);
                                    } else {
                                        LoggingEventBuilder completion =
                                                log.atInfo()
                                                        .addKeyValue(
                                                                "event.action",
                                                                "http.response.sent")
                                                        .addKeyValue("http.request.method", method)
                                                        .addKeyValue(
                                                                "http.response.status_code", status)
                                                        .addKeyValue("http.request.id", requestId)
                                                        .addKeyValue(
                                                                "event.duration", durationNanos)
                                                        .addKeyValue(
                                                                "event.duration_ms",
                                                                durationNanos / 1_000_000)
                                                        .addKeyValue(
                                                                "http.request.parameters",
                                                                request.parameters())
                                                        .addKeyValue(
                                                                "http.request.path_parameters",
                                                                pathParameters)
                                                        .addKeyValue(
                                                                "http.response.headers",
                                                                responseHeaders)
                                                        .addKeyValue(
                                                                "http.response.body", responseBody);
                                        if (route != null) {
                                            completion.addKeyValue("http.route", routeTemplate);
                                        }
                                        completion.log("HTTP response sent");
                                        log.atInfo()
                                                .addKeyValue("event.action", "request.ended")
                                                .addKeyValue("event.end", endedAt.toString())
                                                .addKeyValue("http.request.method", method)
                                                .addKeyValue("http.request.id", requestId)
                                                .addKeyValue("http.response.status_code", status)
                                                .addKeyValue("event.duration", durationNanos)
                                                .addKeyValue(
                                                        "event.duration_ms",
                                                        durationNanos / 1_000_000)
                                                .log("HTTP request ended");
                                    }
                                }));
    }

    private void withLoggingContext(Map<String, String> context, Runnable task) {
        Map<String, String> previous = MDC.getCopyOfContextMap();
        try {
            if (context == null) MDC.clear();
            else MDC.setContextMap(context);
            task.run();
        } catch (RuntimeException exception) {
            log.warn("HTTP log event could not be sanitized");
        } finally {
            if (previous == null) MDC.clear();
            else MDC.setContextMap(previous);
        }
    }

    private record RequestLogData(
            String requestId,
            Instant receivedAt,
            String method,
            String path,
            Map<String, Object> parameters,
            Map<String, Object> headers,
            byte[] bodyBytes,
            boolean bodyTruncated,
            String contentType,
            Object preparedBody,
            Map<String, String> loggingContext,
            Map<String, Object> pathParameters,
            String route) {}

    private static final class BoundedContentCachingRequestWrapper
            extends ContentCachingRequestWrapper {
        private boolean truncated;
        private Map<String, String[]> observedParameters;
        private HttpServletResponse asyncResponse;

        private BoundedContentCachingRequestWrapper(HttpServletRequest request, int limit) {
            super(request, limit);
        }

        @Override
        protected void handleContentOverflow(int contentCacheLimit) {
            truncated = true;
        }

        private boolean bodyTruncated() {
            return truncated;
        }

        @Override
        public String getParameter(String name) {
            String value = super.getParameter(name);
            captureParameters();
            return value;
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            Map<String, String[]> values = super.getParameterMap();
            captureParameters(values);
            return values;
        }

        @Override
        public java.util.Enumeration<String> getParameterNames() {
            var values = super.getParameterNames();
            captureParameters();
            return values;
        }

        @Override
        public String[] getParameterValues(String name) {
            String[] values = super.getParameterValues(name);
            captureParameters();
            return values;
        }

        private Map<String, String[]> observedParameters() {
            if (observedParameters == null) return null;
            var copy = new LinkedHashMap<String, String[]>();
            observedParameters.forEach((key, values) -> copy.put(key, values.clone()));
            return copy;
        }

        private void captureParameters() {
            captureParameters(super.getParameterMap());
        }

        private void captureParameters(Map<String, String[]> values) {
            observedParameters = new LinkedHashMap<>();
            values.forEach((key, value) -> observedParameters.put(key, value.clone()));
        }

        private void setAsyncResponse(HttpServletResponse response) {
            this.asyncResponse = response;
        }

        @Override
        public AsyncContext startAsync() {
            return super.getRequest().startAsync(this, asyncResponse);
        }

        @Override
        public AsyncContext startAsync(
                jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
            return super.getRequest().startAsync(request, response);
        }
    }
}
