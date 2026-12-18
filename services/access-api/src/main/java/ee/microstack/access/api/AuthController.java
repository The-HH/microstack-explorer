package ee.microstack.access.api;

import static ee.microstack.access.constants.AccessApiConstants.API_AUTH_PATH;
import static ee.microstack.access.constants.AccessApiConstants.BEARER_TOKEN_TYPE;
import static ee.microstack.access.constants.AccessApiConstants.JWT_ROLES_CLAIM;
import static ee.microstack.access.constants.AccessApiConstants.JWT_SESSION_ID_CLAIM;
import static ee.microstack.access.constants.AccessApiConstants.MAX_ACCESS_TOKEN_LIFETIME_SECONDS;
import static ee.microstack.access.constants.AccessApiConstants.REFRESH_COOKIE_NAME;
import static ee.microstack.access.constants.AccessApiConstants.REFRESH_COOKIE_PATH;
import static ee.microstack.access.constants.AccessApiConstants.REFRESH_COOKIE_SAME_SITE;
import static ee.microstack.access.constants.AccessApiConstants.REFRESH_REQUEST_HEADER;
import static ee.microstack.access.constants.AccessApiConstants.REFRESH_REQUEST_HEADER_VALUE;

import ee.microstack.access.security.LoginRateLimiter;
import ee.microstack.access.security.RefreshTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(API_AUTH_PATH)
public class AuthController {
    private final AuthenticationManager authenticationManager;
    private final JwtEncoder jwtEncoder;
    private final Clock clock;
    private final LoginRateLimiter loginRateLimiter;
    private final String audience;
    private final String issuer;
    private final long expiresInSeconds;
    private final RefreshTokenService refreshTokens;
    private final boolean refreshCookieSecure;
    private final long refreshTokenLifetimeSeconds;

    @Autowired
    public AuthController(
            AuthenticationManager authenticationManager,
            JwtEncoder jwtEncoder,
            Clock clock,
            LoginRateLimiter loginRateLimiter,
            @Value("${security.jwt.audience}") String audience,
            @Value("${security.jwt.issuer}") String issuer,
            @Value("${security.jwt.expires-in-seconds}") long expiresInSeconds,
            RefreshTokenService refreshTokens,
            @Value("${security.refresh-cookie-secure}") boolean refreshCookieSecure,
            @Value("${security.refresh-token.expires-in-seconds}")
                    long refreshTokenLifetimeSeconds) {
        if (expiresInSeconds < 1 || expiresInSeconds > MAX_ACCESS_TOKEN_LIFETIME_SECONDS) {
            throw new IllegalArgumentException(
                    "JWT expiration must be between 1 and "
                            + MAX_ACCESS_TOKEN_LIFETIME_SECONDS
                            + " seconds");
        }
        this.authenticationManager = authenticationManager;
        this.jwtEncoder = jwtEncoder;
        this.clock = clock;
        this.loginRateLimiter = loginRateLimiter;
        this.audience = audience;
        this.issuer = issuer;
        this.expiresInSeconds = expiresInSeconds;
        this.refreshTokens = refreshTokens;
        this.refreshCookieSecure = refreshCookieSecure;
        this.refreshTokenLifetimeSeconds = refreshTokenLifetimeSeconds;
    }

    AuthController(
            AuthenticationManager authenticationManager,
            JwtEncoder jwtEncoder,
            Clock clock,
            LoginRateLimiter loginRateLimiter,
            String audience,
            String issuer,
            long expiresInSeconds) {
        this(
                authenticationManager,
                jwtEncoder,
                clock,
                loginRateLimiter,
                audience,
                issuer,
                expiresInSeconds,
                null,
                false,
                604_800);
    }

    @PostMapping("/token")
    public ResponseEntity<TokenResponse> createToken(
            @Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        var permit =
                loginRateLimiter
                        .tryAcquire(httpRequest.getRemoteAddr(), request.username())
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.TOO_MANY_REQUESTS,
                                                "Too many login attempts"));
        Authentication auth;
        try {
            auth =
                    authenticationManager.authenticate(
                            UsernamePasswordAuthenticationToken.unauthenticated(
                                    request.username(), request.password()));
        } catch (BadCredentialsException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        } catch (RuntimeException exception) {
            loginRateLimiter.release(permit);
            throw exception;
        }
        loginRateLimiter.release(permit);
        List<String> roles =
                auth.getAuthorities().stream()
                        .map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                        .toList();
        ResponseEntity.BodyBuilder response =
                ResponseEntity.ok().cacheControl(CacheControl.noStore());
        String sessionId = null;
        if (refreshTokens != null) {
            RefreshTokenService.IssuedToken issued = refreshTokens.issue(auth.getName());
            sessionId = issued.sessionId();
            response.header("Set-Cookie", refreshCookie(issued.refreshToken()).toString());
        }
        String token = createAccessToken(auth.getName(), roles, sessionId);
        return response.body(new TokenResponse(token, BEARER_TOKEN_TYPE, expiresInSeconds));
    }

    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshToken,
            @RequestHeader(REFRESH_REQUEST_HEADER) String refreshRequest) {
        requireRefreshRequest(refreshRequest);
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(refreshToken);
        if (rotation == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
        return responseForRotation(rotation);
    }

    @PostMapping("/session")
    public ResponseEntity<TokenResponse> restoreSession(
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshToken,
            @RequestHeader(REFRESH_REQUEST_HEADER) String refreshRequest) {
        requireRefreshRequest(refreshRequest);
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(refreshToken);
        if (rotation == null) {
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        }
        return responseForRotation(rotation);
    }

    private ResponseEntity<TokenResponse> responseForRotation(
            RefreshTokenService.Rotation rotation) {
        ResponseEntity.BodyBuilder response =
                ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if (rotation.rotated()) {
            response.header("Set-Cookie", refreshCookie(rotation.refreshToken()).toString());
        }
        RefreshTokenService.Identity identity = rotation.identity();
        return response.body(
                new TokenResponse(
                        createAccessToken(
                                identity.subject(), List.of(identity.role()), rotation.sessionId()),
                        BEARER_TOKEN_TYPE,
                        expiresInSeconds));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshToken,
            @RequestHeader(REFRESH_REQUEST_HEADER) String refreshRequest) {
        requireRefreshRequest(refreshRequest);
        refreshTokens.revoke(refreshToken);
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .header("Set-Cookie", expiredRefreshCookie().toString())
                .build();
    }

    @PostMapping("/validate-session")
    public ResponseEntity<Void> validateSession() {
        return ResponseEntity.noContent().build();
    }

    private void requireRefreshRequest(String refreshRequest) {
        if (!REFRESH_REQUEST_HEADER_VALUE.equals(refreshRequest)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid refresh request header");
        }
    }

    private ResponseCookie refreshCookie(String value) {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, value)
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite(REFRESH_COOKIE_SAME_SITE)
                .path(REFRESH_COOKIE_PATH)
                .maxAge(Duration.ofSeconds(refreshTokenLifetimeSeconds))
                .build();
    }

    private ResponseCookie expiredRefreshCookie() {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite(REFRESH_COOKIE_SAME_SITE)
                .path(REFRESH_COOKIE_PATH)
                .maxAge(0)
                .build();
    }

    private String createAccessToken(String subject, List<String> roles, String sessionId) {
        Instant now = clock.instant();
        JwtClaimsSet.Builder claimsBuilder =
                JwtClaimsSet.builder()
                        .issuer(issuer)
                        .subject(subject)
                        .audience(List.of(audience))
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(expiresInSeconds))
                        .claim(JWT_ROLES_CLAIM, roles);
        if (sessionId != null) claimsBuilder.claim(JWT_SESSION_ID_CLAIM, sessionId);
        JwtClaimsSet claims = claimsBuilder.build();
        return jwtEncoder
                .encode(
                        JwtEncoderParameters.from(
                                JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    public record LoginRequest(
            @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9._@+-]+") String username,
            @NotBlank @Size(max = 256) String password) {}

    public record TokenResponse(String accessToken, String tokenType, long expiresIn) {}
}
