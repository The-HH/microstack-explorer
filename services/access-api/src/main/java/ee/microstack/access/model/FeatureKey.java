package ee.microstack.access.model;

import java.util.List;

public enum FeatureKey {
    ELECTRICITY("electricity"),
    COURSES("courses"),
    GARFIELD("garfield");

    private final String key;

    FeatureKey(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static FeatureKey fromKey(String key) {
        for (FeatureKey feature : values()) {
            if (feature.key.equals(key)) {
                return feature;
            }
        }
        throw new IllegalArgumentException("Unknown feature key");
    }

    public static List<String> allKeys() {
        return List.of(values()).stream().map(FeatureKey::key).sorted().toList();
    }
}
