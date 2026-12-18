package ee.microstack.electricity.model;

import java.time.Instant;

public record EicAccess(
        long id, String personId, String eic, Instant validFrom, Instant validUntil) {}
