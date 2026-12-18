package ee.microstack.starter.web.logging;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

final class BoundedContentCaptureResponseWrapper extends HttpServletResponseWrapper {
    private final int limit;
    private final ByteArrayOutputStream captured = new ByteArrayOutputStream();
    private final StringBuilder capturedCharacters = new StringBuilder();
    private ServletOutputStream outputStream;
    private PrintWriter writer;
    private boolean writerRequested;
    private boolean outputStreamRequested;
    private boolean truncated;

    BoundedContentCaptureResponseWrapper(HttpServletResponse response, int limit) {
        super(response);
        this.limit = limit;
    }

    @Override
    public ServletOutputStream getOutputStream() throws IOException {
        if (writerRequested) {
            throw new IllegalStateException("getWriter() has already been called");
        }
        outputStreamRequested = true;
        if (outputStream == null) {
            outputStream = new CapturingServletOutputStream(super.getOutputStream());
        }
        return outputStream;
    }

    @Override
    public PrintWriter getWriter() throws IOException {
        if (outputStreamRequested) {
            throw new IllegalStateException("getOutputStream() has already been called");
        }
        writerRequested = true;
        if (writer == null) {
            writer = new PrintWriter(new CapturingWriter(super.getWriter()), false);
        }
        return writer;
    }

    @Override
    public void flushBuffer() throws IOException {
        if (writer != null) {
            writer.flush();
        } else if (outputStream != null) {
            outputStream.flush();
        }
        super.flushBuffer();
    }

    @Override
    public void resetBuffer() {
        super.resetBuffer();
        captured.reset();
        capturedCharacters.setLength(0);
        truncated = false;
    }

    @Override
    public void reset() {
        super.reset();
        captured.reset();
        capturedCharacters.setLength(0);
        truncated = false;
    }

    @Override
    public void sendError(int status) throws IOException {
        super.sendError(status);
        captured.reset();
        capturedCharacters.setLength(0);
        truncated = false;
    }

    @Override
    public void sendError(int status, String message) throws IOException {
        super.sendError(status, message);
        captured.reset();
        capturedCharacters.setLength(0);
        truncated = false;
    }

    @Override
    public void sendRedirect(String location) throws IOException {
        super.sendRedirect(location);
        captured.reset();
        capturedCharacters.setLength(0);
        truncated = false;
    }

    byte[] capturedBody() {
        if (writerRequested) {
            byte[] writerBytes = capturedCharacters.toString().getBytes(responseCharset());
            int length = Math.min(writerBytes.length, limit);
            if (writerBytes.length > limit) {
                truncated = true;
            }
            return java.util.Arrays.copyOf(writerBytes, length);
        }
        return captured.toByteArray();
    }

    boolean bodyTruncated() {
        return truncated;
    }

    private Charset responseCharset() {
        String encoding = getCharacterEncoding();
        if (encoding == null) {
            return StandardCharsets.ISO_8859_1;
        }
        try {
            return Charset.forName(encoding);
        } catch (IllegalArgumentException exception) {
            return StandardCharsets.UTF_8;
        }
    }

    private void capture(byte[] bytes, int offset, int length) {
        int remaining = limit - captured.size();
        int capturedLength = Math.min(remaining, length);
        if (capturedLength > 0) {
            captured.write(bytes, offset, capturedLength);
        }
        if (capturedLength < length) {
            truncated = true;
        }
    }

    private final class CapturingServletOutputStream extends ServletOutputStream {
        private final ServletOutputStream delegate;

        private CapturingServletOutputStream(ServletOutputStream delegate) {
            this.delegate = delegate;
        }

        @Override
        public void write(int value) throws IOException {
            delegate.write(value);
            byte[] singleByte = {(byte) value};
            capture(singleByte, 0, 1);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            delegate.write(bytes, offset, length);
            capture(bytes, offset, length);
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }

        @Override
        public boolean isReady() {
            return delegate.isReady();
        }

        @Override
        public void setWriteListener(WriteListener writeListener) {
            delegate.setWriteListener(writeListener);
        }
    }

    private final class CapturingWriter extends Writer {
        private final Writer delegate;

        private CapturingWriter(Writer delegate) {
            this.delegate = delegate;
        }

        @Override
        public void write(char[] chars, int offset, int length) throws IOException {
            delegate.write(chars, offset, length);
            int remaining = Math.max(0, limit - capturedCharacters.length());
            int capturedLength = Math.min(remaining, length);
            if (capturedLength > 0) {
                capturedCharacters.append(chars, offset, capturedLength);
            }
            if (capturedLength < length) {
                truncated = true;
            }
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }
}
