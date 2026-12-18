package ee.microstack.courses.integration.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class RestAccessApiFeatureClientTest {
    private MockRestServiceServer server;
    private RestAccessApiFeatureClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://access-api.test");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new RestAccessApiFeatureClient(builder.build());
    }

    @Test
    void propagatesUnauthorizedWhenAccessApiRejectsTheAccessToken() {
        server.expect(requestTo("http://access-api.test/api/users/me/features"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer expired-token"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.hasFeature("expired-token", "courses"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        exception ->
                                assertThat(((ResponseStatusException) exception).getStatusCode())
                                        .isEqualTo(HttpStatus.UNAUTHORIZED));
        server.verify();
    }

    @Test
    void returnsServiceUnavailableWhenAccessApiIsUnavailable() {
        server.expect(requestTo("http://access-api.test/api/users/me/features"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.hasFeature("active-token", "courses"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        exception ->
                                assertThat(((ResponseStatusException) exception).getStatusCode())
                                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        server.verify();
    }

    @Test
    void detectsFeatureReturnedByAccessApi() {
        server.expect(requestTo("http://access-api.test/api/users/me/features"))
                .andRespond(
                        withSuccess(
                                "[\"courses\"]",
                                org.springframework.http.MediaType.APPLICATION_JSON));

        assertThat(client.hasFeature("active-token", "courses")).isTrue();
        server.verify();
    }
}
