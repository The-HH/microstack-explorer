package ee.microstack.electricity.constants;

import java.time.ZoneId;

/** Shared domain and protocol constants for the electricity API. */
public final class ElectricityConstants {
    public static final ZoneId LOCAL_TIME_ZONE = ZoneId.of("Europe/Tallinn");
    public static final int CONSUMPTION_SCALE = 3;
    public static final int HOURS_PER_DAY = 24;
    public static final int MAX_EIC_LENGTH = 64;
    public static final int MIN_JWT_SECRET_LENGTH_BYTES = 32;
    public static final String SUPER_ADMIN_ROLE = "SUPER_ADMIN";

    private ElectricityConstants() {}
}
