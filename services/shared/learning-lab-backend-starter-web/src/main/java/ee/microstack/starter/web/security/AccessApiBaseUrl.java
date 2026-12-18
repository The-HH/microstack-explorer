package ee.microstack.starter.web.security;

import java.net.URI;

public final class AccessApiBaseUrl {
    private AccessApiBaseUrl() {}

    public static String validate(String baseUrl, boolean allowHttp) {
        URI uri;
        try {
            uri = URI.create(baseUrl);
        } catch (IllegalArgumentException exception) {
            throw invalidBaseUrl();
        }

        String scheme = uri.getScheme();
        boolean https = "https".equalsIgnoreCase(scheme);
        boolean allowedHttp = allowHttp && "http".equalsIgnoreCase(scheme);
        if (uri.getHost() == null
                || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null
                || !(https || allowedHttp)) {
            throw invalidBaseUrl();
        }
        return baseUrl;
    }

    private static IllegalStateException invalidBaseUrl() {
        return new IllegalStateException(
                "ACCESS_API_BASE_URL must be an absolute HTTPS URL; HTTP is allowed only in local and test profiles");
    }
}
