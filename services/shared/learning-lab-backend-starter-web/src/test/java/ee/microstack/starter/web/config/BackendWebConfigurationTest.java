package ee.microstack.starter.web.config;

import static org.assertj.core.api.Assertions.assertThat;

import ee.microstack.starter.web.logging.HttpLogDispatcher;
import ee.microstack.starter.web.request.RequestContext;
import ee.microstack.starter.web.security.AccessApiSessionJwtValidator;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.server.resource.BearerTokenError;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import tools.jackson.databind.ObjectMapper;

class BackendWebConfigurationTest {
    private final BackendWebConfiguration configuration = new BackendWebConfiguration();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void registersRequestLoggingFilterAtExpectedPrecedence() {
        HttpLogDispatcher dispatcher = configuration.httpLogDispatcher();
        try {
            FilterRegistrationBean<?> registration =
                    configuration.requestLoggingFilter(
                            objectMapper, dispatcher, 1024, 12, 3, 80, 4, true);

            assertThat(registration.getFilter()).isNotNull();
            assertThat(registration.getOrder()).isEqualTo(Integer.MIN_VALUE + 2);
        } finally {
            dispatcher.close();
        }
    }

    @Test
    void authenticationFailureReturnsProblemJsonAndPreservesRequestId() throws Exception {
        MockHttpServletRequest request = requestWithId("req-auth");
        MockHttpServletResponse response = new MockHttpServletResponse();

        configuration
                .apiAuthenticationEntryPoint(objectMapper)
                .commence(request, response, new InsufficientAuthenticationException("missing"));

        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getHeader(RequestContext.REQUEST_ID_HEADER)).isEqualTo("req-auth");
        assertThat(response.getContentAsString())
                .contains("Authentication is required.", "req-auth");
    }

    @Test
    void malformedAuthenticationRequestUsesSafeBadRequestDetail() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        OAuth2AuthenticationException invalidRequest =
                new OAuth2AuthenticationException(
                        new BearerTokenError(
                                "invalid_request", HttpStatus.BAD_REQUEST, "private detail", null));

        configuration
                .apiAuthenticationEntryPoint(objectMapper)
                .commence(new MockHttpServletRequest(), response, invalidRequest);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(response.getContentAsString())
                .contains("The authentication request is invalid.")
                .doesNotContain("private detail");
    }

    @Test
    void sessionValidationOutageReturnsServiceUnavailableWithoutLeakingDetails() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        JwtValidationException validationException =
                new JwtValidationException(
                        "private detail",
                        java.util.List.of(
                                new OAuth2Error(
                                        AccessApiSessionJwtValidator
                                                .SESSION_VALIDATION_UNAVAILABLE_ERROR_CODE,
                                        "private detail",
                                        null)));

        configuration
                .apiAuthenticationEntryPoint(objectMapper)
                .commence(
                        new MockHttpServletRequest(),
                        response,
                        new InvalidBearerTokenException("invalid token", validationException));

        assertThat(response.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        assertThat(response.getContentAsString())
                .contains("Session validation is temporarily unavailable.")
                .doesNotContain("private detail");
    }

    @Test
    void accessDeniedReturnsForbiddenProblemWithoutLeakingExceptionMessage() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        configuration
                .apiAccessDeniedHandler(objectMapper)
                .handle(request, response, new AccessDeniedException("private detail"));

        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(response.getContentAsString())
                .contains("You are not allowed to access this resource.")
                .doesNotContain("private detail");
        assertThat(response.getHeader(RequestContext.REQUEST_ID_HEADER)).isNull();
    }

    private MockHttpServletRequest requestWithId(String id) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestContext.REQUEST_ID_ATTRIBUTE, id);
        return request;
    }
}
