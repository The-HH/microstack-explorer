package ee.microstack.starter.web.error;

import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(Exception.class)
    protected ResponseEntity<Object> handleUnexpectedException(
            Exception exception, WebRequest request) {
        return handleExceptionInternal(
                exception, null, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        return validationResponse(
                exception, headers, status, request, exception.getBindingResult().getAllErrors());
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<ApiFieldError> errors = new ArrayList<>();
        for (ParameterValidationResult result : exception.getParameterValidationResults()) {
            String parameter = parameterName(result);
            if (result instanceof ParameterErrors parameterErrors) {
                errors.addAll(toFieldErrors(parameterErrors.getAllErrors(), parameter));
            } else {
                for (MessageSourceResolvable error : result.getResolvableErrors()) {
                    errors.add(toFieldError(error, parameter));
                }
            }
        }
        exception.getCrossParameterValidationResults().stream()
                .map(error -> toFieldError(error, "request"))
                .forEach(errors::add);
        return validationResponse(exception, headers, status, request, errors);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception,
            Object body,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        if (status.is5xxServerError()) {
            log.atError()
                    .addKeyValue("event.action", "http.request.failed")
                    .addKeyValue("http.response.status_code", status.value())
                    .addKeyValue("error.type", exception.getClass().getName())
                    .setCause(exception)
                    .log("Unhandled request failure");
        }

        ProblemDetail problem = body instanceof ProblemDetail detail ? detail : null;
        if (problem == null) {
            problem = ProblemDetail.forStatus(status);
        }
        problem.setStatus(status.value());
        boolean validationProblem =
                ProblemDetailsFactory.VALIDATION_ERROR_TYPE.equals(problem.getType());
        if (!validationProblem) {
            problem.setTitle(titleFor(status));
            problem.setDetail(detailFor(exception, status));
        }
        ProblemDetailsFactory.addOccurrence(problem, request);

        HttpHeaders responseHeaders = new HttpHeaders();
        responseHeaders.putAll(headers);
        responseHeaders.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return super.handleExceptionInternal(exception, problem, responseHeaders, status, request);
    }

    private ResponseEntity<Object> validationResponse(
            Exception exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request,
            List<ObjectError> fieldErrors) {
        return validationResponse(
                exception, headers, status, request, toFieldErrors(fieldErrors, "request"));
    }

    private ResponseEntity<Object> validationResponse(
            Exception exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request,
            Iterable<ApiFieldError> fieldErrors) {
        ProblemDetail problem =
                ProblemDetailsFactory.create(
                        status,
                        "Validation failed",
                        "One or more request values are invalid.",
                        request);
        problem.setType(ProblemDetailsFactory.VALIDATION_ERROR_TYPE);
        problem.setProperty("errors", fieldErrors);
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    private List<ApiFieldError> toFieldErrors(List<ObjectError> errors, String defaultField) {
        return errors.stream().map(error -> toFieldError(error, defaultField)).toList();
    }

    private ApiFieldError toFieldError(MessageSourceResolvable error, String defaultField) {
        String field =
                error instanceof FieldError fieldError ? fieldError.getField() : defaultField;
        String[] codes = error.getCodes();
        String code = codes == null || codes.length == 0 ? "invalid" : codes[codes.length - 1];
        String message =
                error.getDefaultMessage() == null ? "Invalid value." : error.getDefaultMessage();
        return new ApiFieldError(field, code, message);
    }

    private String parameterName(ParameterValidationResult result) {
        String name = result.getMethodParameter().getParameterName();
        return name == null ? "parameter" + result.getMethodParameter().getParameterIndex() : name;
    }

    private String titleFor(HttpStatusCode status) {
        HttpStatus knownStatus = HttpStatus.resolve(status.value());
        return knownStatus == null ? "HTTP error" : knownStatus.getReasonPhrase();
    }

    private String detailFor(Exception exception, HttpStatusCode status) {
        if (status.is5xxServerError()) {
            return "An unexpected server error occurred.";
        }
        if (exception instanceof ResponseStatusException responseStatus
                && responseStatus.getReason() != null
                && !responseStatus.getReason().isBlank()) {
            return responseStatus.getReason();
        }
        return switch (status.value()) {
            case 400 -> "The request could not be processed.";
            case 401 -> "Authentication is required.";
            case 403 -> "You are not allowed to access this resource.";
            case 404 -> "The requested resource was not found.";
            case 405 -> "The request method is not supported for this resource.";
            case 415 -> "The request media type is not supported.";
            case 429 -> "Too many requests.";
            default -> "The request could not be processed.";
        };
    }
}
