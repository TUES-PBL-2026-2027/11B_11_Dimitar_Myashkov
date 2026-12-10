package bg.veloroute.core.routing;

/**
 * How much climbing a rider wants on a trip, as metres of climb per kilometre of route.
 * Starting values; calibrate them together with the difficulty weights.
 */
public enum Hilliness {
    FLAT(0, 6),
    SOME_HILLS(6, 15),
    HILLY(15, Double.POSITIVE_INFINITY);

    private final double minClimbPerKm;
    private final double maxClimbPerKm;

    Hilliness(double minClimbPerKm, double maxClimbPerKm) {
        this.minClimbPerKm = minClimbPerKm;
        this.maxClimbPerKm = maxClimbPerKm;
    }

    public boolean matches(double climbPerKm) {
        return climbPerKm >= minClimbPerKm && climbPerKm < maxClimbPerKm;
    }

    /** How far, in metres per km, a climb rate is from this band; 0 inside it. */
    public double distanceOutside(double climbPerKm) {
        if (climbPerKm < minClimbPerKm) {
            return minClimbPerKm - climbPerKm;
        }
        return climbPerKm >= maxClimbPerKm ? climbPerKm - maxClimbPerKm : 0;
    }
}
