package ee.microstack.courses.integration.access;

import ee.microstack.starter.web.security.AccessApiBaseUrl;
import java.time.Duration;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class RestAccessApiFeatureClient implements AccessApiFeatureClient {
    private final RestClient restClient;

    @Autowired
    public RestAccessApiFeatureClient(
            @Value("${services.access-api.base-url}") String baseUrl, Environment environment) {
        boolean allowHttp = environment.acceptsProfiles(Profiles.of("local", "test"));
        String validatedBaseUrl = AccessApiBaseUrl.validate(baseUrl, allowHttp);
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        this.restClient =
                RestClient.builder()
                        .baseUrl(validatedBaseUrl)
                        .requestFactory(requestFactory)
                        .build();
    }

    RestAccessApiFeatureClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public boolean hasFeature(String bearerToken, String featureKey) {
        try {
            String[] features =
                    restClient
                            .get()
                            .uri("/api/users/me/features")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                            .retrieve()
                            .body(String[].class);
            return features != null && Arrays.asList(features).contains(featureKey);
        } catch (HttpClientErrorException.Unauthorized exception) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Access token is no longer authorized");
        } catch (RestClientException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Access authorization service unavailable");
        }
    }
}
