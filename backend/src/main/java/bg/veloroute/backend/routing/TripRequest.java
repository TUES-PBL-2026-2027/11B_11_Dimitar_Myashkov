package bg.veloroute.backend.routing;

import bg.veloroute.core.routing.Hilliness;

import java.util.Objects;

/**
 * A trip of a chosen length from {@code from}: to {@code to} (A→B), to {@code stop} and back
 * (round trip), or with neither a loop back home. At most one of {@code to} and {@code stop} is set.
 */
public record TripRequest(LatLon from, LatLon to, LatLon stop, double km, Hilliness hilliness,
                          BikeType bike, boolean pushing) {

    public static final double MAX_KM = 300;

    public TripRequest {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(hilliness, "hilliness");
        Objects.requireNonNull(bike, "bike");
        if (to != null && stop != null) {
            throw new IllegalArgumentException("Give either 'to' (A→B) or 'stop' (round trip), not both");
        }
        if (!(km > 0 && km <= MAX_KM)) {
            throw new IllegalArgumentException("km must be between 0 and " + (int) MAX_KM);
        }
    }

    public TripMode mode() {
        return to != null ? TripMode.A_TO_B : stop != null ? TripMode.ROUND_TRIP : TripMode.LOOP;
    }
}
