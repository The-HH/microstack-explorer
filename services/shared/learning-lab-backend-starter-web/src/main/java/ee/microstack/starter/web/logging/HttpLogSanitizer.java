package ee.microstack.starter.web.logging;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.ObjectMapper;

final class HttpLogSanitizer {
    private static final String REDACTED = "[REDACTED]";
    private static final Set<String> SENSITIVE_KEY_PARTS =
            Set.of(
                    "password",
                    "passwd",
                    "secret",
                    "token",
                    "authorization",
                    "cookie",
                    "credential",
                    "apikey",
                    "privatekey",
                    "clientsecret",
                    "username",
                    "userid",
                    "resourceid",
                    "subject",
                    "email",
                    "query",
                    "search",
                    "comment",
                    "description",
                    "detail",
                    "message",
                    "note",
                    "phone",
                    "mobile",
                    "address",
                    "firstname",
                    "lastname",
                    "fullname",
                    "givenname",
                    "familyname",
                    "displayname",
                    "dateofbirth",
                    "birthdate",
                    "nationalid",
                    "personalcode",
                    "personalid",
                    "ssn",
                    "passport",
                    "taxidentifier",
                    "taxid",
                    "governmentid",
                    "iban",
                    "bankaccount",
                    "accountnumber",
                    "cardnumber",
                    "creditcard",
                    "cardholder",
                    "cvv",
                    "cvc",
                    "securitycode",
                    "signingkey",
                    "encryptionkey",
                    "forwardedfor",
                    "clientip",
                    "ipaddress",
                    "realip",
                    "location");

    private final ObjectMapper objectMapper;
    private final int maxFields;
    private final int maxValuesPerField;
    private final int maxValueLength;
    private final int maxNestingDepth;

    HttpLogSanitizer(
            ObjectMapper objectMapper,
            int maxFields,
            int maxValuesPerField,
            int maxValueLength,
            int maxNestingDepth) {
        if (maxFields < 1 || maxValuesPerField < 1 || maxValueLength < 1 || maxNestingDepth < 1) {
            throw new IllegalArgumentException("HTTP log sanitization limits must be positive");
        }
        this.objectMapper = objectMapper;
        this.maxFields = maxFields;
        this.maxValuesPerField = maxValuesPerField;
        this.maxValueLength = maxValueLength;
        this.maxNestingDepth = maxNestingDepth;
    }

    Map<String, Object> requestParameters(HttpServletRequest request) {
        return requestParameters(request.getParameterMap());
    }

    Map<String, Object> requestParameters(Map<String, String[]> parameters) {
        return sanitizeParameters(parameters);
    }

    Map<String, Object> requestParametersAtArrival(HttpServletRequest request) {
        MediaType mediaType = parseMediaType(request.getContentType());
        if (mediaType == null
                || !(MediaType.APPLICATION_FORM_URLENCODED.includes(mediaType)
                        || MediaType.MULTIPART_FORM_DATA.includes(mediaType))) {
            return requestParameters(request);
        }

        String query = request.getQueryString();
        if (query == null || query.isBlank()) {
            return Map.of();
        }
        Charset charset = requestCharset(request);
        var parameters = new LinkedHashMap<String, List<String>>();
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            try {
                String name = URLDecoder.decode(parts[0], charset);
                String value = parts.length == 1 ? "" : URLDecoder.decode(parts[1], charset);
                parameters.computeIfAbsent(name, ignored -> new ArrayList<>()).add(value);
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed query components in the diagnostic log.
            }
        }
        var arrayParameters = new LinkedHashMap<String, String[]>();
        parameters.forEach(
                (name, values) -> arrayParameters.put(name, values.toArray(String[]::new)));
        return sanitizeParameters(arrayParameters);
    }

    Map<String, Object> pathParameters(HttpServletRequest request) {
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(variables instanceof Map<?, ?> map)) {
            return Map.of();
        }
        var parameters = new LinkedHashMap<String, String[]>();
        for (var entry : map.entrySet()) {
            if (entry.getKey() instanceof String name) {
                parameters.put(name, new String[] {String.valueOf(entry.getValue())});
            }
        }
        return sanitizeParameters(parameters);
    }

    Map<String, Object> requestHeaders(HttpServletRequest request) {
        var headers = new LinkedHashMap<String, List<String>>();
        var names = request.getHeaderNames();
        if (names != null) {
            while (names.hasMoreElements() && headers.size() < maxFields) {
                String name = names.nextElement();
                var values = new ArrayList<String>();
                var headerValues = request.getHeaders(name);
                while (headerValues.hasMoreElements() && values.size() < maxValuesPerField) {
                    values.add(headerValues.nextElement());
                }
                if (headerValues.hasMoreElements()) values.add("[truncated]");
                headers.put(name, values);
            }
            if (names.hasMoreElements()) {
                headers.put("_truncated", List.of("true"));
            }
        }
        return requestHeaders(headers);
    }

    Map<String, Object> requestHeaders(Map<String, List<String>> source) {
        var headers = new LinkedHashMap<String, Object>();
        int count = 0;
        for (var entry : source.entrySet()) {
            if (count++ >= maxFields) {
                headers.put("_truncated", true);
                break;
            }
            headers.put(
                    entry.getKey(),
                    isSensitive(entry.getKey()) ? REDACTED : limitValues(entry.getValue()));
        }
        return headers;
    }

    Map<String, Object> responseHeaders(HttpServletResponse response) {
        var headers = new LinkedHashMap<String, Object>();
        int count = 0;
        for (String name : response.getHeaderNames()) {
            if (count++ >= maxFields) {
                headers.put("_truncated", true);
                break;
            }
            var values = new ArrayList<String>();
            var headerValues = response.getHeaders(name).iterator();
            while (headerValues.hasNext() && values.size() < maxValuesPerField) {
                values.add(headerValues.next());
            }
            if (headerValues.hasNext()) values.add("[truncated]");
            headers.put(name, isSensitive(name) ? REDACTED : limitValues(values));
        }
        return headers;
    }

    private List<String> limitValues(List<String> values) {
        var limited = values.stream().limit(maxValuesPerField).map(this::limit).toList();
        if (values.size() > maxValuesPerField) {
            var withMarker = new ArrayList<>(limited);
            withMarker.add("[truncated]");
            return withMarker;
        }
        return limited;
    }

    Object body(byte[] bytes, String contentType, boolean truncated, String direction) {
        if (truncated) {
            return "[omitted: " + direction + " body exceeded the logging limit]";
        }
        MediaType mediaType = parseMediaType(contentType);
        if (mediaType != null && MediaType.APPLICATION_FORM_URLENCODED.includes(mediaType)) {
            return "[omitted: form values are logged as request parameters]";
        }
        if (mediaType != null
                && !(MediaType.APPLICATION_JSON.includes(mediaType)
                        || mediaType.getSubtype().endsWith("+json"))) {
            return "[omitted: unsupported content type]";
        }
        if (bytes.length == 0) {
            return null;
        }
        if (mediaType == null) {
            return "[omitted: unsupported content type]";
        }
        try {
            Charset charset =
                    mediaType.getCharset() == null
                            ? StandardCharsets.UTF_8
                            : mediaType.getCharset();
            Object parsed = objectMapper.readValue(new String(bytes, charset), Object.class);
            if (!(parsed instanceof Map<?, ?> || parsed instanceof List<?>)) {
                return "[omitted: JSON body must have an object or array shape]";
            }
            return sanitizeJson(parsed, 0);
        } catch (RuntimeException exception) {
            return "[omitted: invalid JSON]";
        }
    }

    String prettyBody(Object body) {
        if (body == null) {
            return "<empty>";
        }
        if (body instanceof Map<?, ?> || body instanceof List<?>) {
            try {
                return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(body);
            } catch (RuntimeException exception) {
                return String.valueOf(body);
            }
        }
        return String.valueOf(body);
    }

    private Map<String, Object> sanitizeParameters(Map<String, String[]> parameters) {
        var sanitized = new LinkedHashMap<String, Object>();
        int count = 0;
        for (var entry : parameters.entrySet()) {
            if (count++ >= maxFields) {
                sanitized.put("_truncated", true);
                break;
            }
            if (isSensitive(entry.getKey())) {
                sanitized.put(limit(entry.getKey()), REDACTED);
            } else {
                String[] values = entry.getValue();
                var limitedValues = new ArrayList<String>();
                for (int i = 0; i < values.length && i < maxValuesPerField; i++) {
                    limitedValues.add(limit(values[i]));
                }
                if (values.length > maxValuesPerField) {
                    limitedValues.add("[truncated]");
                }
                sanitized.put(limit(entry.getKey()), limitedValues);
            }
        }
        return sanitized;
    }

    private Object sanitizeJson(Object value, int depth) {
        if (depth >= maxNestingDepth) {
            return "[maximum nesting reached]";
        }
        if (value instanceof Map<?, ?> map) {
            var result = new LinkedHashMap<String, Object>();
            int count = 0;
            for (var entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key)) {
                    continue;
                }
                if (count++ >= maxFields) {
                    result.put("_truncated", true);
                    break;
                }
                result.put(
                        limit(key),
                        isSensitive(key) ? REDACTED : sanitizeJson(entry.getValue(), depth + 1));
            }
            return result;
        }
        if (value instanceof List<?> list) {
            var result = new ArrayList<Object>();
            for (int i = 0; i < list.size() && i < maxFields; i++) {
                result.add(sanitizeJson(list.get(i), depth + 1));
            }
            if (list.size() > maxFields) {
                result.add("[truncated]");
            }
            return result;
        }
        return value instanceof String text ? limit(text) : value;
    }

    private boolean isSensitive(String name) {
        String normalized = name.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        return normalized.equals("name")
                || normalized.equals("telephone")
                || normalized.contains("name")
                        && (normalized.contains("first")
                                || normalized.contains("last")
                                || normalized.contains("full")
                                || normalized.contains("given")
                                || normalized.contains("family")
                                || normalized.contains("display"))
                || SENSITIVE_KEY_PARTS.stream().anyMatch(normalized::contains);
    }

    private String limit(String value) {
        if (value == null) {
            return value;
        }
        String bounded =
                value.length() <= maxValueLength
                        ? value
                        : value.substring(0, maxValueLength) + "[truncated]";
        return bounded.replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t");
    }

    private MediaType parseMediaType(String contentType) {
        if (contentType == null) {
            return null;
        }
        try {
            return MediaType.parseMediaType(contentType);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private Charset requestCharset(HttpServletRequest request) {
        String encoding = request.getCharacterEncoding();
        if (encoding == null) {
            return StandardCharsets.UTF_8;
        }
        try {
            return Charset.forName(encoding);
        } catch (IllegalArgumentException exception) {
            return StandardCharsets.UTF_8;
        }
    }
}
