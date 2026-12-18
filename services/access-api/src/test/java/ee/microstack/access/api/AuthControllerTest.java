package ee.microstack.access.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ee.microstack.access.security.LoginRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.server.ResponseStatusException;

class AuthControllerTest {
    @Test
    void issuesNoStoreBearerTokenWithExpectedClaims() {
        AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
        Authentication authentication = mock(Authentication.class);
        JwtEncoder jwtEncoder = mock(JwtEncoder.class);
        Clock clock = Clock.fixed(Instant.parse("2026-11-24T10:00:00Z"), ZoneOffset.UTC);
        HttpServletRequest request = mock(HttpServletRequest.class);
        LoginRateLimiter rateLimiter = mock(LoginRateLimiter.class);
        var permit = new LoginRateLimiter.Permit("attempt-id");
        when(request.getRemoteAddr()).thenReturn("192.0.2.10");
        when(rateLimiter.tryAcquire("192.0.2.10", "demo1")).thenReturn(Optional.of(permit));
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authentication);
        when(authentication.getName()).thenReturn("user-subject");
        doReturn(List.of(new SimpleGrantedAuthority("ROLE_USER")))
                .when(authentication)
                .getAuthorities();
        when(jwtEncoder.encode(any(JwtEncoderParameters.class)))
                .thenReturn(
                        Jwt.withTokenValue("signed-token")
                                .header("alg", "HS256")
                                .claim("sub", "user-subject")
                                .build());
        AuthController controller =
                new AuthController(
                        authenticationManager,
                        jwtEncoder,
                        clock,
                        rateLimiter,
                        "microstack-api",
                        "microstack-access-api",
                        900L);

        var response =
                controller.createToken(
                        new AuthController.LoginRequest("demo1", "demo-password"), request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("signed-token", response.getBody().accessToken());
        assertEquals("Bearer", response.getBody().tokenType());
        assertEquals(900, response.getBody().expiresIn());
        assertNotNull(response.getHeaders().getCacheControl());
        assertTrue(response.getHeaders().getCacheControl().contains("no-store"));
        verify(rateLimiter).release(permit);
        verify(jwtEncoder)
                .encode(
                        argThat(
                                parameters -> {
                                    var claims = parameters.getClaims();
                                    return claims.getSubject().equals("user-subject")
                                            && claims.getClaimAsString("iss")
                                                    .equals("microstack-access-api")
                                            && claims.getAudience()
                                                    .equals(List.of("microstack-api"))
                                            && claims.getIssuedAt().equals(clock.instant())
                                            && claims.getExpiresAt()
                                                    .equals(clock.instant().plusSeconds(900))
                                            && claims.getClaimAsStringList("roles")
                                                    .equals(List.of("USER"));
                                }));
    }

    @Test
    void rejectsFurtherLoginAttemptsAfterConfiguredLimit() {
        AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
        doThrow(new BadCredentialsException("Invalid credentials"))
                .when(authenticationManager)
                .authenticate(any());
        HttpServletRequest request = mock(HttpServletRequest.class);
        LoginRateLimiter rateLimiter = mock(LoginRateLimiter.class);
        AtomicInteger acquiredAttempts = new AtomicInteger();
        when(request.getRemoteAddr()).thenReturn("192.0.2.10");
        when(rateLimiter.tryAcquire(anyString(), anyString()))
                .thenAnswer(
                        invocation ->
                                acquiredAttempts.incrementAndGet() <= 2
                                        ? Optional.of(
                                                new LoginRateLimiter.Permit(
                                                        "attempt-" + acquiredAttempts.get()))
                                        : Optional.empty());
        AuthController controller =
                new AuthController(
                        authenticationManager,
                        mock(JwtEncoder.class),
                        Clock.systemUTC(),
                        rateLimiter,
                        "microstack-api",
                        "microstack-access-api",
                        900L);
        AuthController.LoginRequest invalidCredentials =
                new AuthController.LoginRequest("unknown", "wrong");

        for (int attempt = 0; attempt < 2; attempt++) {
            ResponseStatusException unauthorized =
                    assertThrows(
                            ResponseStatusException.class,
                            () -> controller.createToken(invalidCredentials, request));
            assertEquals(HttpStatus.UNAUTHORIZED, unauthorized.getStatusCode());
        }

        ResponseStatusException rateLimited =
                assertThrows(
                        ResponseStatusException.class,
                        () -> controller.createToken(invalidCredentials, request));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, rateLimited.getStatusCode());
        verify(authenticationManager, times(2)).authenticate(any());
    }

    @Test
    void releasesLoginAttemptWhenAuthenticationFailsUnexpectedly() {
        AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
        doThrow(new IllegalStateException("Authentication service unavailable"))
                .when(authenticationManager)
                .authenticate(any());
        HttpServletRequest request = mock(HttpServletRequest.class);
        LoginRateLimiter rateLimiter = mock(LoginRateLimiter.class);
        var permit = new LoginRateLimiter.Permit("attempt-id");
        when(request.getRemoteAddr()).thenReturn("192.0.2.10");
        when(rateLimiter.tryAcquire("192.0.2.10", "demo1")).thenReturn(Optional.of(permit));
        AuthController controller =
                new AuthController(
                        authenticationManager,
                        mock(JwtEncoder.class),
                        Clock.systemUTC(),
                        rateLimiter,
                        "microstack-api",
                        "microstack-access-api",
                        900L);

        assertThrows(
                IllegalStateException.class,
                () ->
                        controller.createToken(
                                new AuthController.LoginRequest("demo1", "password"), request));

        verify(rateLimiter).release(permit);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, 86_401})
    void rejectsJwtLifetimeOutsideAllowedRangeAtStartup(long expiresInSeconds) {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new AuthController(
                                mock(AuthenticationManager.class),
                                mock(JwtEncoder.class),
                                Clock.systemUTC(),
                                mock(LoginRateLimiter.class),
                                "microstack-api",
                                "microstack-access-api",
                                expiresInSeconds));
    }
}
