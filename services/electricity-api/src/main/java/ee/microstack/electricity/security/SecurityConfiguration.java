package ee.microstack.electricity.security;

import ee.microstack.electricity.constants.ElectricityConstants;
import ee.microstack.starter.web.security.AccessApiBaseUrl;
import ee.microstack.starter.web.security.AccessApiSessionJwtValidator;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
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
    JwtDecoder jwtDecoder(
            @Value("${security.jwt.secret}") String secret,
            @Value("${security.jwt.issuer}") String issuer,
            @Value("${security.jwt.audience}") String audience,
            AccessApiSessionJwtValidator sessionValidator) {
        return createJwtDecoder(secret, issuer, audience, sessionValidator);
    }

    @Bean
    AccessApiSessionJwtValidator accessApiSessionJwtValidator(
            @Value("${services.access-api.base-url}") String baseUrl, Environment environment) {
        boolean allowHttp = environment.acceptsProfiles(Profiles.of("local", "test"));
        return new AccessApiSessionJwtValidator(
                AccessApiBaseUrl.validate(baseUrl, allowHttp), allowHttp);
    }

    JwtDecoder jwtDecoder(String secret, String issuer, String audience) {
        return createJwtDecoder(
                secret, issuer, audience, jwt -> OAuth2TokenValidatorResult.success());
    }

    private JwtDecoder createJwtDecoder(
            String secret,
            String issuer,
            String audience,
            OAuth2TokenValidator<Jwt> sessionValidator) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < ElectricityConstants.MIN_JWT_SECRET_LENGTH_BYTES)
            throw new IllegalStateException("JWT_SECRET must contain at least 32 UTF-8 bytes");
        SecretKey key = new SecretKeySpec(bytes, "HmacSHA256");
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
                            : sessionValidator.validate(jwt);
                });
        return decoder;
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationConverter converter,
            AuthenticationEntryPoint apiAuthenticationEntryPoint,
            AccessDeniedHandler apiAccessDeniedHandler)
            throws Exception {
        return http.cors(cors -> {})
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(
                        auth ->
                                auth.requestMatchers("/actuator/health")
                                        .permitAll()
                                        .requestMatchers(
                                                "/actuator/metrics", "/actuator/metrics/**")
                                        .hasRole(ElectricityConstants.SUPER_ADMIN_ROLE)
                                        .anyRequest()
                                        .authenticated())
                .oauth2ResourceServer(
                        rs ->
                                rs.authenticationEntryPoint(apiAuthenticationEntryPoint)
                                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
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
                List.of(HttpHeaders.ACCEPT, HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
