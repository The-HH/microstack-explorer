package ee.microstack.starter.web.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

class BoundedContentCaptureResponseWrapperTest {
    @Test
    void capturesOnlyConfiguredBytesWhileForwardingTheFullResponse() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        var wrapper = new BoundedContentCaptureResponseWrapper(response, 5);
        byte[] body = "{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8);

        wrapper.getOutputStream().write(body);

        assertThat(response.getContentAsByteArray()).isEqualTo(body);
        assertThat(wrapper.capturedBody()).isEqualTo(Arrays.copyOf(body, 5));
        assertThat(wrapper.bodyTruncated()).isTrue();
    }

    @Test
    void resetBufferDropsPreviouslyCapturedBytes() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        var wrapper = new BoundedContentCaptureResponseWrapper(response, 32);
        wrapper.getOutputStream().write("discard".getBytes(StandardCharsets.UTF_8));

        wrapper.resetBuffer();
        wrapper.getOutputStream().write("keep".getBytes(StandardCharsets.UTF_8));

        assertThat(response.getContentAsString()).isEqualTo("keep");
        assertThat(wrapper.capturedBody()).isEqualTo("keep".getBytes(StandardCharsets.UTF_8));
        assertThat(wrapper.bodyTruncated()).isFalse();
    }

    @Test
    void snapshotsWriterBodyWithoutFlushingTheResponse() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        var wrapper = new BoundedContentCaptureResponseWrapper(response, 32);
        byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);

        wrapper.getWriter().write(new String(body, StandardCharsets.UTF_8));

        assertThat(wrapper.capturedBody()).isEqualTo(body);
        wrapper.flushBuffer();
        assertThat(response.getContentAsByteArray()).isEqualTo(body);
    }

    @Test
    void enforcesServletWriterAndOutputStreamExclusivity() throws Exception {
        var writerWrapper =
                new BoundedContentCaptureResponseWrapper(new MockHttpServletResponse(), 8);
        writerWrapper.getWriter();
        assertThatThrownBy(writerWrapper::getOutputStream)
                .isInstanceOf(IllegalStateException.class);

        var streamWrapper =
                new BoundedContentCaptureResponseWrapper(new MockHttpServletResponse(), 8);
        streamWrapper.getOutputStream();
        assertThatThrownBy(streamWrapper::getWriter).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void resetsCapturedBodyAfterErrorAndRedirectAndHonorsResponseCharset() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setCharacterEncoding("UTF-8");
        var wrapper = new BoundedContentCaptureResponseWrapper(response, 8);
        wrapper.getWriter().write("discard");
        wrapper.sendError(400);
        wrapper.getWriter().write("é");
        assertThat(wrapper.capturedBody()).isEqualTo("é".getBytes(StandardCharsets.UTF_8));
        assertThat(wrapper.bodyTruncated()).isFalse();

        var redirectWrapper =
                new BoundedContentCaptureResponseWrapper(new MockHttpServletResponse(), 8);
        redirectWrapper.getOutputStream().write("discard".getBytes(StandardCharsets.UTF_8));
        redirectWrapper.sendRedirect("/next");
        assertThat(redirectWrapper.capturedBody()).isEmpty();
        assertThat(redirectWrapper.bodyTruncated()).isFalse();
    }

    @Test
    void outputStreamForwardsSingleByteAndMarksTruncation() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        var wrapper = new BoundedContentCaptureResponseWrapper(response, 1);
        var stream = wrapper.getOutputStream();
        stream.write('a');
        stream.write('b');

        assertThat(response.getContentAsString()).isEqualTo("ab");
        assertThat(wrapper.capturedBody()).containsExactly((byte) 'a');
        assertThat(wrapper.bodyTruncated()).isTrue();
    }
}
