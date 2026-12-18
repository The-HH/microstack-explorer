package ee.microstack.courses.integration.access;

public interface AccessApiFeatureClient {
    boolean hasFeature(String bearerToken, String featureKey);
}
