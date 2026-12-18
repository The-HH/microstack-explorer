package ee.microstack.starter.web.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ee.microstack.starter.web.request.RequestContext;
import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.MethodValidationResult;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.server.ResponseStatusException;

class ApiExceptionHandlerTest {
    @Test
    void returnsProblemDetailForUnexpectedApplicationException() throws Exception {
        MockMvc mockMvc =
                MockMvcBuilders.standaloneSetup(new FailingController())
                        .setControllerAdvice(new ApiExceptionHandler())
                        .build();

        String responseBody =
                mockMvc.perform(
                                get("/failure")
                                        .requestAttr(
                                                RequestContext.REQUEST_ID_ATTRIBUTE, "request-456"))
                        .andExpect(status().isInternalServerError())
                        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                        .andExpect(
                                jsonPath("$.detail").value("An unexpected server error occurred."))
                        .andExpect(jsonPath("$.requestId").value("request-456"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(responseBody).doesNotContain("database-password", "secret");
    }

    @Test
    void hidesInternalReasonFromServerErrorAndIncludesRequestId() {
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletRequest.setAttribute(RequestContext.REQUEST_ID_ATTRIBUTE, "request-123");
        var request = new ServletWebRequest(servletRequest);

        ResponseEntity<Object> response =
                new ExposedApiExceptionHandler()
                        .handle(
                                new ResponseStatusException(
                                        HttpStatus.INTERNAL_SERVER_ERROR,
                                        "database-password=secret"),
                                HttpStatus.INTERNAL_SERVER_ERROR,
                                request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        ProblemDetail problem = (ProblemDetail) response.getBody();
        assertThat(problem.getDetail()).isEqualTo("An unexpected server error occurred.");
        assertThat(problem.getProperties()).containsEntry("requestId", "request-123");
        assertThat(problem.getDetail()).doesNotContain("database-password", "secret");
    }

    @Test
    void mapsKnownClientErrorAndKeepsSafeResponseHeaders() {
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        var request = new ServletWebRequest(servletRequest);
        HttpHeaders headers = new HttpHeaders();
        headers.add("Allow", "GET");

        ResponseEntity<Object> response =
                new ExposedApiExceptionHandler()
                        .handle(
                                new IllegalStateException("ignored"),
                                headers,
                                HttpStatus.METHOD_NOT_ALLOWED,
                                request);

        ProblemDetail problem = (ProblemDetail) response.getBody();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getHeaders().getFirst("Allow")).isEqualTo("GET");
        assertThat(problem.getTitle()).isEqualTo("Method Not Allowed");
        assertThat(problem.getDetail())
                .isEqualTo("The request method is not supported for this resource.");
        assertThat(problem.getInstance()).isNotNull();
    }

    @Test
    void usesResponseStatusReasonForClientErrorsAndGenericTitleForUnknownStatus() {
        var request = new ServletWebRequest(new MockHttpServletRequest());
        ExposedApiExceptionHandler handler = new ExposedApiExceptionHandler();

        ProblemDetail notFound =
                (ProblemDetail)
                        handler.handle(
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "missing item"),
                                        HttpStatus.NOT_FOUND,
                                        request)
                                .getBody();
        assertThat(notFound.getDetail()).isEqualTo("missing item");

        ProblemDetail custom =
                (ProblemDetail)
                        handler.handle(
                                        new IllegalStateException("ignored"),
                                        new HttpHeaders(),
                                        HttpStatusCode.valueOf(499),
                                        request)
                                .getBody();
        assertThat(custom.getTitle()).isEqualTo("HTTP error");
        assertThat(custom.getDetail()).isEqualTo("The request could not be processed.");
    }

    @Test
    void mapsAllCommonClientStatusesToSafeDetails() {
        var request = new ServletWebRequest(new MockHttpServletRequest());
        ExposedApiExceptionHandler handler = new ExposedApiExceptionHandler();
        var expectedDetails =
                java.util.Map.of(
                        HttpStatus.BAD_REQUEST, "The request could not be processed.",
                        HttpStatus.UNAUTHORIZED, "Authentication is required.",
                        HttpStatus.FORBIDDEN, "You are not allowed to access this resource.",
                        HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                                "The request media type is not supported.",
                        HttpStatus.TOO_MANY_REQUESTS, "Too many requests.");

        expectedDetails.forEach(
                (status, detail) -> {
                    ProblemDetail problem =
                            (ProblemDetail)
                                    handler.handle(
                                                    new IllegalStateException("private"),
                                                    status,
                                                    request)
                                            .getBody();
                    assertThat(problem.getDetail()).isEqualTo(detail);
                });
    }

    @Test
    void returnsStructuredFieldAndObjectErrorsForInvalidRequestBody() throws Exception {
        MethodParameter parameter = methodParameter("invalid", String.class);
        var bindingResult = new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.addError(new FieldError("request", "email", "Invalid email."));
        bindingResult.addError(new ObjectError("request", new String[0], null, null));
        var exception = new MethodArgumentNotValidException(parameter, bindingResult);
        var request = new ServletWebRequest(new MockHttpServletRequest());

        ResponseEntity<Object> response =
                new ExposedApiExceptionHandler().handleInvalidArgument(exception, request);

        ProblemDetail problem = (ProblemDetail) response.getBody();
        assertThat(problem.getTitle()).isEqualTo("Validation failed");
        assertThat(problem.getType().toString())
                .isEqualTo("urn:microstack:problem:validation-error");
        assertThat(problem.getProperties().get("errors"))
                .isEqualTo(
                        List.of(
                                new ApiFieldError("email", "invalid", "Invalid email."),
                                new ApiFieldError("request", "invalid", "Invalid value.")));
    }

    @Test
    void combinesMethodParameterBeanAndCrossParameterValidationErrors() throws Exception {
        MethodParameter parameter = methodParameter("invalid", String.class);
        var beanErrors = new BeanPropertyBindingResult(new Object(), "payload");
        beanErrors.addError(new FieldError("payload", "email", "Invalid email."));
        var parameterErrors =
                new ParameterErrors(parameter, "payload", beanErrors, null, null, null);
        var resolvable =
                new DefaultMessageSourceResolvable(new String[] {"min"}, null, "Too small.");
        var parameterResult =
                new ParameterValidationResult(
                        parameter, "bad", List.of(resolvable), null, null, null, null);
        Method method = FailingController.class.getDeclaredMethod("invalid", String.class);
        var validationResult =
                MethodValidationResult.create(
                        new FailingController(),
                        method,
                        List.of(parameterErrors, parameterResult),
                        List.of(
                                new DefaultMessageSourceResolvable(
                                        new String[0], null, "Invalid combination.")));
        var exception = new HandlerMethodValidationException(validationResult);
        var request = new ServletWebRequest(new MockHttpServletRequest());

        ResponseEntity<Object> response =
                new ExposedApiExceptionHandler().handleMethodValidation(exception, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(((ProblemDetail) response.getBody()).getProperties().get("errors"))
                .isEqualTo(
                        List.of(
                                new ApiFieldError("email", "invalid", "Invalid email."),
                                new ApiFieldError("field", "min", "Too small."),
                                new ApiFieldError("request", "invalid", "Invalid combination.")));
    }

    private MethodParameter methodParameter(String name, Class<?>... parameterTypes)
            throws NoSuchMethodException {
        return new MethodParameter(
                FailingController.class.getDeclaredMethod(name, parameterTypes), 0);
    }

    private static final class ExposedApiExceptionHandler extends ApiExceptionHandler {
        private ResponseEntity<Object> handle(
                Exception exception, HttpStatus status, ServletWebRequest request) {
            return handleExceptionInternal(exception, null, new HttpHeaders(), status, request);
        }

        private ResponseEntity<Object> handle(
                Exception exception,
                HttpHeaders headers,
                HttpStatusCode status,
                ServletWebRequest request) {
            return handleExceptionInternal(exception, null, headers, status, request);
        }

        private ResponseEntity<Object> handleInvalidArgument(
                MethodArgumentNotValidException exception, ServletWebRequest request) {
            return handleMethodArgumentNotValid(
                    exception, new HttpHeaders(), exception.getStatusCode(), request);
        }

        private ResponseEntity<Object> handleMethodValidation(
                HandlerMethodValidationException exception, ServletWebRequest request) {
            return handleHandlerMethodValidationException(
                    exception, new HttpHeaders(), exception.getStatusCode(), request);
        }
    }

    @RestController
    private static final class FailingController {
        void invalid(String field) {}

        @GetMapping("/failure")
        String fail() {
            throw new IllegalStateException("database-password=secret");
        }
    }
}
