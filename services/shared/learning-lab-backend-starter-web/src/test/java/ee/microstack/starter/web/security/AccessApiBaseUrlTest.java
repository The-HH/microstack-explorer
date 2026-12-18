package ee.microstack.starter.web.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.Test;

class AccessApiBaseUrlTest {
    @Test
    void acceptsHttpsOutsideLocalProfiles() {
        assertThat(AccessApiBaseUrl.validate("https://access-api.example", false))
                .isEqualTo("https://access-api.example");
    }

    @Test
    void acceptsHttpOnlyWhenExplicitlyAllowed() {
        assertThat(AccessApiBaseUrl.validate("http://localhost:8081", true))
                .isEqualTo("http://localhost:8081");
    }

    @Test
    void rejectsHttpWhenNotExplicitlyAllowed() {
        assertThatIllegalStateException()
                .isThrownBy(() -> AccessApiBaseUrl.validate("http://access-api.example", false));
    }

    @Test
    void rejectsNonHttpSchemesAndUrisWithCredentials() {
        assertThatIllegalStateException()
                .isThrownBy(() -> AccessApiBaseUrl.validate("ftp://access-api.example", true));
        assertThatIllegalStateException()
                .isThrownBy(
                        () ->
                                AccessApiBaseUrl.validate(
                                        "https://user:password@access-api.example", false));
    }
}
