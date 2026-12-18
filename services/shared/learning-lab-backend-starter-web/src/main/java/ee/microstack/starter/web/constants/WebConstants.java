package ee.microstack.starter.web.constants;

import java.time.Duration;

/** Shared protocol and logging identifiers used across the web starter. */
public final class WebConstants {
    public static final String REQUEST_ID_HEADER = "X-Request-ID";
    public static final String REQUEST_ID_ATTRIBUTE_SUFFIX = ".requestId";
    public static final String REQUEST_ID_MDC_KEY = "requestId";
    public static final String TRACE_ID_MDC_KEY = "traceId";

    public static final String SESSION_ID_CLAIM = "sid";
    public static final String VALIDATE_SESSION_PATH = "/api/auth/validate-session";
    // Cached-session acceptance also bounds logout propagation during Access API outages.
    public static final Duration SESSION_VALIDATION_CACHE_TTL = Duration.ofSeconds(60);
    public static final int SESSION_VALIDATION_CACHE_MAX_SIZE = 10_000;
    public static final Duration ACCESS_API_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration ACCESS_API_READ_TIMEOUT = Duration.ofSeconds(3);

    private WebConstants() {}
}
