package ee.microstack.starter.web.error;

import ee.microstack.starter.web.constants.WebConstants;
import ee.microstack.starter.web.request.RequestContext;
import java.net.URI;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.context.request.WebRequest;

public final class ProblemDetailsFactory {
    static final URI VALIDATION_ERROR_TYPE = URI.create("urn:microstack:problem:validation-error");

    private ProblemDetailsFactory() {}

    public static ProblemDetail create(
            HttpStatusCode status, String title, String detail, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setTitle(title);
        problem.setDetail(detail);
        addOccurrence(problem, request);
        return problem;
    }

    public static void addOccurrence(ProblemDetail problem, WebRequest request) {
        if (problem.getInstance() == null) {
            problem.setInstance(URI.create("urn:uuid:" + UUID.randomUUID()));
        }
        String traceId = MDC.get(WebConstants.TRACE_ID_MDC_KEY);
        if (traceId != null && !traceId.isBlank()) {
            problem.setProperty("traceId", traceId);
        }
        String requestId = RequestContext.requestId(request);
        if (requestId != null) {
            problem.setProperty("requestId", requestId);
        }
    }
}
