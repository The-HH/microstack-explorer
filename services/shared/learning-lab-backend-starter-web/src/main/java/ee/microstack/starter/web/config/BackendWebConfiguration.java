package ee.microstack.starter.web.config;

import ee.microstack.starter.web.error.ProblemDetailsFactory;
import ee.microstack.starter.web.logging.HttpLogDispatcher;
import ee.microstack.starter.web.logging.RequestLoggingFilter;
import ee.microstack.starter.web.request.RequestContext;
import ee.microstack.starter.web.security.AccessApiSessionJwtValidator;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.context.request.ServletWebRequest;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class BackendWebConfiguration {
    @Bean(destroyMethod = "close")
    HttpLogDispatcher httpLogDispatcher() {
        return new HttpLogDispatcher();
    }

    @Bean
    FilterRegistrationBean<RequestLoggingFilter> requestLoggingFilter(
            ObjectMapper objectMapper,
            HttpLogDispatcher httpLogDispatcher,
            @Value("${observability.http-log.max-body-bytes}") int maxBodyBytes,
            @Value("${observability.http-log.max-fields}") int maxFields,
            @Value("${observability.http-log.max-values-per-field}") int maxValuesPerField,
            @Value("${observability.http-log.max-value-length}") int maxValueLength,
            @Value("${observability.http-log.max-nesting-depth}") int maxNestingDepth,
            @Value("${observability.http-log.readable}") boolean readableLocalLog) {
        FilterRegistrationBean<RequestLoggingFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(
                new RequestLoggingFilter(
                        objectMapper,
                        httpLogDispatcher,
                        maxBodyBytes,
                        maxFields,
                        maxValuesPerField,
                        maxValueLength,
                        maxNestingDepth,
                        readableLocalLog));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 2);
        return registration;
    }

    @Bean
    AuthenticationEntryPoint apiAuthenticationEntryPoint(ObjectMapper objectMapper) {
        BearerTokenAuthenticationEntryPoint bearerEntryPoint =
                new BearerTokenAuthenticationEntryPoint();
        return (request, response, exception) -> {
            if (hasSessionValidationFailure(exception)) {
                writeProblem(
                        objectMapper,
                        request,
                        response,
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Session validation is temporarily unavailable.");
                return;
            }
            bearerEntryPoint.commence(request, response, exception);
            HttpStatusCode status = HttpStatusCode.valueOf(response.getStatus());
            String detail =
                    status.value() == HttpStatus.BAD_REQUEST.value()
                            ? "The authentication request is invalid."
                            : "Authentication is required.";
            writeProblem(objectMapper, request, response, status, detail);
        };
    }

    private boolean hasSessionValidationFailure(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof JwtValidationException jwtValidationException
                    && jwtValidationException.getErrors().stream()
                            .anyMatch(
                                    error ->
                                            AccessApiSessionJwtValidator
                                                    .SESSION_VALIDATION_UNAVAILABLE_ERROR_CODE
                                                    .equals(error.getErrorCode()))) {
                return true;
            }
        }
        return false;
    }

    @Bean
    AccessDeniedHandler apiAccessDeniedHandler(ObjectMapper objectMapper) {
        BearerTokenAccessDeniedHandler bearerDeniedHandler = new BearerTokenAccessDeniedHandler();
        return (request, response, exception) -> {
            bearerDeniedHandler.handle(request, response, exception);
            writeProblem(
                    objectMapper,
                    request,
                    response,
                    HttpStatus.FORBIDDEN,
                    "You are not allowed to access this resource.");
        };
    }

    private void writeProblem(
            ObjectMapper objectMapper,
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatusCode status,
            String detail)
            throws IOException {
        response.setStatus(status.value());
        String requestId = RequestContext.requestId(new ServletWebRequest(request));
        if (requestId != null) {
            response.setHeader(RequestContext.REQUEST_ID_HEADER, requestId);
        }
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(
                response.getOutputStream(),
                ProblemDetailsFactory.create(
                        status, titleFor(status), detail, new ServletWebRequest(request)));
    }

    private String titleFor(HttpStatusCode status) {
        HttpStatus knownStatus = HttpStatus.resolve(status.value());
        return knownStatus == null ? "HTTP error" : knownStatus.getReasonPhrase();
    }
}
