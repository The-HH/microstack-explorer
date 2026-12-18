package ee.microstack.access.constants;

/** Shared protocol names and fixed limits used by the Access API. */
public final class AccessApiConstants {
    public static final String API_ROOT_PATH = "/api";
    public static final String API_AUTH_PATH = API_ROOT_PATH + "/auth";
    public static final String API_AUTH_TOKEN_PATH = API_AUTH_PATH + "/token";
    public static final String API_AUTH_REFRESH_PATH = API_AUTH_PATH + "/refresh";
    public static final String API_AUTH_SESSION_PATH = API_AUTH_PATH + "/session";
    public static final String API_AUTH_LOGOUT_PATH = API_AUTH_PATH + "/logout";
    public static final String API_USERS_PATH = "/api/users";
    public static final String API_ADMIN_USERS_PATH = "/api/admin/users";
    public static final String API_FEATURES_PATH = "/api/features";

    public static final String REFRESH_COOKIE_NAME = "refresh_token";
    public static final String REFRESH_COOKIE_PATH = API_AUTH_PATH;
    public static final String REFRESH_COOKIE_SAME_SITE = "Strict";
    public static final String REFRESH_REQUEST_HEADER = "X-Refresh-Request";
    public static final String REFRESH_REQUEST_HEADER_VALUE = "1";
    public static final String AUTHORIZATION_HEADER = "Authorization";
    public static final String CONTENT_TYPE_HEADER = "Content-Type";
    public static final String ACCEPT_HEADER = "Accept";
    public static final String BEARER_TOKEN_TYPE = "Bearer";

    public static final String JWT_ROLES_CLAIM = "roles";
    public static final String JWT_SESSION_ID_CLAIM = "sid";
    public static final String ROLE_AUTHORITY_PREFIX = "ROLE_";

    public static final long MAX_ACCESS_TOKEN_LIFETIME_SECONDS = 86_400;
    public static final long MAX_REFRESH_TOKEN_LIFETIME_SECONDS = 2_592_000;
    public static final long MAX_REFRESH_ROTATION_GRACE_SECONDS = 30;

    private AccessApiConstants() {}
}
