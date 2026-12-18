package ee.microstack.starter.web.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.ContentCachingRequestWrapper;
import tools.jackson.databind.ObjectMapper;

class HttpLogSanitizerTest {
    private final HttpLogSanitizer sanitizer =
            new HttpLogSanitizer(new ObjectMapper(), 64, 8, 256, 16);

    @Test
    void masksSensitiveNestedJsonFieldsBeforePrettyPrinting() {
        Object body =
                sanitizer.body(
                        """
                    {"role":"USER","password":"do-not-log","profile":{"email":"person@example.test"}}
                    """
                                .getBytes(StandardCharsets.UTF_8),
                        "application/json",
                        false,
                        "request");

        String prettyBody = sanitizer.prettyBody(body);

        assertThat(prettyBody)
                .contains("\n")
                .contains("\"role\" : \"USER\"")
                .contains("\"password\" : \"[REDACTED]\"")
                .contains("\"email\" : \"[REDACTED]\"")
                .doesNotContain("do-not-log", "person@example.test");
    }

    @Test
    void omitsOversizedInvalidAndUnsupportedBodies() {
        assertThat(sanitizer.body(new byte[] {1, 2}, "application/json", true, "response"))
                .isEqualTo("[omitted: response body exceeded the logging limit]");
        assertThat(
                        sanitizer.body(
                                "{invalid}".getBytes(StandardCharsets.UTF_8),
                                "application/json",
                                false,
                                "request"))
                .isEqualTo("[omitted: invalid JSON]");
        assertThat(
                        sanitizer.body(
                                "username=demo".getBytes(StandardCharsets.UTF_8),
                                "application/x-www-form-urlencoded",
                                false,
                                "request"))
                .isEqualTo("[omitted: form values are logged as request parameters]");
    }

    @Test
    void masksSensitiveParametersAndHeaders() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("resourceType", "COURSE");
        request.addParameter("resourceId", "private-course-id");
        request.addHeader("Authorization", "Bearer secret-token");
        request.addHeader("Accept", "application/json");
        var wrappedRequest = new ContentCachingRequestWrapper(request, 1024);

        assertThat(sanitizer.requestParameters(wrappedRequest))
                .containsEntry("resourceType", java.util.List.of("COURSE"))
                .containsEntry("resourceId", "[REDACTED]");
        assertThat(sanitizer.requestHeaders(request))
                .containsEntry("Authorization", "[REDACTED]")
                .containsEntry("Accept", java.util.List.of("application/json"));
    }

    @Test
    void readsFormQueryParametersWithoutConsumingTheFormBody() throws Exception {
        byte[] formBody = "username=body-user".getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContentType("application/x-www-form-urlencoded");
        request.setQueryString("sort=course+name&password=query-secret");
        request.setContent(formBody);

        var parameters = sanitizer.requestParametersAtArrival(request);

        assertThat(parameters)
                .containsEntry("sort", java.util.List.of("course name"))
                .containsEntry("password", "[REDACTED]")
                .doesNotContainKey("username");
        assertThat(request.getInputStream().readAllBytes()).isEqualTo(formBody);
    }

    @Test
    void masksSensitiveResponseHeaders() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.addHeader("Set-Cookie", "session=secret");
        response.addHeader("Content-Type", "application/json");

        assertThat(sanitizer.responseHeaders(response))
                .containsEntry("Set-Cookie", "[REDACTED]")
                .containsEntry("Content-Type", java.util.List.of("application/json"));
    }

    @Test
    void boundsCollectionsStringsAndJsonNesting() {
        HttpLogSanitizer bounded = new HttpLogSanitizer(new ObjectMapper(), 2, 1, 4, 2);
        var source = new java.util.LinkedHashMap<String, String[]>();
        source.put("ordinary", new String[] {"abcdef", "second"});
        source.put("another", new String[] {"value"});
        source.put("extra", new String[] {"hidden"});
        var parameters = bounded.requestParameters(source);
        assertThat(parameters).containsEntry("_truncated", true);
        assertThat(parameters.values().iterator().next())
                .isEqualTo(java.util.List.of("abcd[truncated]", "[truncated]"));

        Object body =
                bounded.body(
                        "{\"outer\":{\"inner\":{\"value\":\"secret\"}}}"
                                .getBytes(StandardCharsets.UTF_8),
                        "application/json",
                        false,
                        "request");
        assertThat(bounded.prettyBody(body)).contains("[maximum nesting reached]");
    }

    @Test
    void handlesScalarJsonEmptyBodiesMalformedMediaTypesAndInvalidQueryEncoding() {
        assertThat(sanitizer.body(new byte[0], "application/json", false, "request")).isNull();
        assertThat(
                        sanitizer.body(
                                "42".getBytes(StandardCharsets.UTF_8),
                                "application/json",
                                false,
                                "request"))
                .isEqualTo("[omitted: JSON body must have an object or array shape]");
        assertThat(
                        sanitizer.body(
                                "{}".getBytes(StandardCharsets.UTF_8),
                                "not a media type",
                                false,
                                "request"))
                .isEqualTo("[omitted: unsupported content type]");
        assertThat(sanitizer.prettyBody(null)).isEqualTo("<empty>");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContentType("application/x-www-form-urlencoded");
        request.setQueryString("bad=%ZZ&safe=value");
        assertThat(sanitizer.requestParametersAtArrival(request))
                .containsEntry("safe", java.util.List.of("value"));
    }

    @Test
    void validatesLimitsAndUsesTruncationMarkersForHeaders() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> new HttpLogSanitizer(new ObjectMapper(), 0, 1, 1, 1))
                .isInstanceOf(IllegalArgumentException.class);

        HttpLogSanitizer bounded = new HttpLogSanitizer(new ObjectMapper(), 1, 1, 5, 1);
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.addHeader("Accept", "one");
        response.addHeader("Accept", "two");
        response.addHeader("Content-Type", "application/json");
        assertThat(bounded.responseHeaders(response))
                .containsEntry("Accept", java.util.List.of("one", "[truncated]"))
                .containsEntry("_truncated", true);
    }

    @Test
    void boundsIncomingHeaderNamesAndValuesAndSanitizesPathVariables() {
        HttpLogSanitizer bounded = new HttpLogSanitizer(new ObjectMapper(), 1, 1, 32, 4);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer private-token");
        request.addHeader("X-Trace", "first");
        request.addHeader("X-Trace", "second");
        assertThat(bounded.requestHeaders(request))
                .containsEntry("Authorization", "[REDACTED]")
                .containsEntry("_truncated", true);

        var pathVariables = new java.util.LinkedHashMap<Object, Object>();
        pathVariables.put("resourceId", "private-id");
        pathVariables.put("slug", "public-slug");
        pathVariables.put(7, "ignored-key");
        request.setAttribute(
                org.springframework.web.servlet.HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE,
                pathVariables);
        HttpLogSanitizer pathSanitizer = new HttpLogSanitizer(new ObjectMapper(), 4, 1, 32, 4);
        assertThat(pathSanitizer.pathParameters(request))
                .containsEntry("resourceId", "[REDACTED]")
                .containsEntry("slug", java.util.List.of("public-slug"));
    }

    @Test
    void boundsJsonArraysAndObjectFieldsWhileSupportingVendorJson() {
        HttpLogSanitizer bounded = new HttpLogSanitizer(new ObjectMapper(), 2, 2, 32, 4);
        Object body =
                bounded.body(
                        "{\"items\":[{\"ok\":1},{\"ok\":2},{\"ok\":3}],\"safe\":\"yes\",\"extra\":\"hidden\"}"
                                .getBytes(StandardCharsets.UTF_8),
                        "application/vnd.example+json",
                        false,
                        "response");

        String safeBody = bounded.prettyBody(body);
        assertThat(safeBody)
                .contains("\"_truncated\" : true", "[truncated]")
                .doesNotContain("hidden");
    }
}
