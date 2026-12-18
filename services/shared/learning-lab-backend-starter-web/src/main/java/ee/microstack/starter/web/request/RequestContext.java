package ee.microstack.starter.web.request;

import ee.microstack.starter.web.constants.WebConstants;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.WebRequest;

public final class RequestContext {
    public static final String REQUEST_ID_ATTRIBUTE =
            RequestContext.class.getName() + WebConstants.REQUEST_ID_ATTRIBUTE_SUFFIX;
    public static final String REQUEST_ID_HEADER = WebConstants.REQUEST_ID_HEADER;

    private RequestContext() {}

    public static String requestId(WebRequest request) {
        Object requestId =
                request.getAttribute(REQUEST_ID_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return requestId instanceof String value ? value : null;
    }
}
