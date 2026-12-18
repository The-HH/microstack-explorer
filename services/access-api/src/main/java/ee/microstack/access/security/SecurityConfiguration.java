package ee.microstack.access.security;

import static ee.microstack.access.constants.AccessApiConstants.ACCEPT_HEADER;
import static ee.microstack.access.constants.AccessApiConstants.API_AUTH_LOGOUT_PATH;
import static ee.microstack.access.constants.AccessApiConstants.API_AUTH_REFRESH_PATH;
import static ee.microstack.access.constants.AccessApiConstants.API_AUTH_SESSION_PATH;
import static ee.microstack.access.constants.AccessApiConstants.API_AUTH_TOKEN_PATH;
import static ee.microstack.access.constants.AccessApiConstants.API_ROOT_PATH;
import static ee.microstack.access.constants.AccessApiConstants.AUTHORIZATION_HEADER;
import static ee.microstack.access.constants.AccessApiConstants.CONTENT_TYPE_HEADER;
import static ee.microstack.access.constants.AccessApiConstants.JWT_ROLES_CLAIM;
import static ee.microstack.access.constants.AccessApiConstants.REFRESH_REQUEST_HEADER;
import static ee.microstack.access.constants.AccessApiConstants.ROLE_AUTHORITY_PREFIX;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import ee.microstack.access.persistence.repository.AccessUserJpaRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.security.autoconfigure.web.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfiguration {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    PasswordEncoder passwordEncoder(
            @Value("${security.password.bcrypt-strength}") int bcryptStrength) {
        if (bcryptStrength < 4 || bcryptStrength > 31) {
            throw new IllegalArgumentException("BCrypt strength must be between 4 and 31");
        }
        return new BCryptPasswordEncoder(bcryptStrength);
    }

    @Bean
    UserDetailsService userDetailsService(AccessUserJpaRepository users) {
        return username ->
                users.findByUsername(username)
                        .map(
                                user ->
                                        User.withUsername(user.getSubject())
                                                .password(user.getPasswordHash())
                                                .roles(user.getRole().name())
                                                .build())
                        .orElseThrow(
                                () ->
                                        new UsernameNotFoundException(
                                                "Invalid username or password"));
    }

    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration configuration)
            throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    SecretKey jwtSecretKey(@Value("${security.jwt.secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32)
            throw new IllegalStateException("JWT_SECRET must contain at least 32 UTF-8 bytes");
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    JwtDecoder jwtDecoder(
            SecretKey key,
            @Value("${security.jwt.issuer}") String issuer,
            @Value("${security.jwt.audience}") String audience,
            ActiveSessionJwtValidator activeSessionValidator) {
        NimbusJwtDecoder decoder =
                NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        OAuth2TokenValidator<Jwt> audienceValidator =
                jwt ->
                        jwt.getAudience().contains(audience)
                                ? OAuth2TokenValidatorResult.success()
                                : OAuth2TokenValidatorResult.failure(
                                        new OAuth2Error("invalid_token", "Invalid audience", null));
        OAuth2TokenValidator<Jwt> standardValidator =
                new DelegatingOAuth2TokenValidator<>(
                        List.of(JwtValidators.createDefaultWithIssuer(issuer), audienceValidator));
        decoder.setJwtValidator(
                jwt -> {
                    OAuth2TokenValidatorResult standardResult = standardValidator.validate(jwt);
                    return standardResult.hasErrors()
                            ? standardResult
                            : activeSessionValidator.validate(jwt);
                });
        return decoder;
    }

    JwtDecoder jwtDecoder(String secret, String issuer, String audience) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32)
            throw new IllegalStateException("JWT_SECRET must contain at least 32 UTF-8 bytes");
        NimbusJwtDecoder decoder =
                NimbusJwtDecoder.withSecretKey(new SecretKeySpec(bytes, "HmacSHA256"))
                        .macAlgorithm(MacAlgorithm.HS256)
                        .build();
        OAuth2TokenValidator<Jwt> audienceValidator =
                jwt ->
                        jwt.getAudience().contains(audience)
                                ? OAuth2TokenValidatorResult.success()
                                : OAuth2TokenValidatorResult.failure(
                                        new OAuth2Error("invalid_token", "Invalid audience", null));
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        List.of(JwtValidators.createDefaultWithIssuer(issuer), audienceValidator)));
        return decoder;
    }

    @Bean
    ActiveSessionJwtValidator activeSessionJwtValidator(RefreshTokenService refreshTokens) {
        return new ActiveSessionJwtValidator(refreshTokens);
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName(JWT_ROLES_CLAIM);
        roles.setAuthorityPrefix(ROLE_AUTHORITY_PREFIX);
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationConverter converter,
            Environment environment,
            AuthenticationEntryPoint apiAuthenticationEntryPoint,
            AccessDeniedHandler apiAccessDeniedHandler,
            @Value("${spring.h2.console.enabled:false}") boolean h2ConsoleEnabled)
            throws Exception {
        boolean allowH2Console =
                h2ConsoleEnabled && environment.acceptsProfiles(Profiles.of("local"));
        return http.cors(cors -> {})
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(
                        auth -> {
                            auth.requestMatchers(
                                            "/actuator/health",
                                            API_AUTH_TOKEN_PATH,
                                            API_AUTH_REFRESH_PATH,
                                            API_AUTH_SESSION_PATH,
                                            API_AUTH_LOGOUT_PATH)
                                    .permitAll();
                            auth.requestMatchers("/actuator/metrics", "/actuator/metrics/**")
                                    .hasRole("SUPER_ADMIN");
                            if (allowH2Console) {
                                auth.requestMatchers(PathRequest.toH2Console()).permitAll();
                            }
                            auth.anyRequest().authenticated();
                        })
                .headers(
                        headers -> {
                            if (allowH2Console) {
                                headers.frameOptions(frameOptions -> frameOptions.sameOrigin());
                            }
                        })
                .oauth2ResourceServer(
                        rs -> rs.jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(apiAuthenticationEntryPoint)
                                        .accessDeniedHandler(apiAccessDeniedHandler))
                .build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${security.cors.allowed-origins}") List<String> allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(
                List.of(
                        ACCEPT_HEADER,
                        CONTENT_TYPE_HEADER,
                        AUTHORIZATION_HEADER,
                        REFRESH_REQUEST_HEADER));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration(API_ROOT_PATH + "/**", config);
        return source;
    }
}
