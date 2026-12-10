package bg.veloroute.core.profile;

import bg.veloroute.core.graph.Barrier;
import bg.veloroute.core.graph.BikeAccess;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Surface;
import bg.veloroute.core.graph.WayType;

import java.util.Arrays;

/**
 * Shared rules for all bike profiles (Template Method pattern).
 *
 * <pre>cost(edge) = length × k_surface × k_infrastructure × k_grade + barrier penalty</pre>
 *
 * Stairs, motorways and ways closed to bikes are rejected here, in a {@code final} method, so no
 * subclass can allow them. Subclasses choose surface factors and may add their own restrictions.
 * The coefficients are starting values, to be calibrated against real rides.
 */
public abstract class BikeProfile implements RoutingProfile {

    // k_infrastructure
    public static final double CYCLEWAY_FACTOR = 0.7;
    public static final double BIKE_PATH_FACTOR = 0.85;
    public static final double QUIET_STREET_FACTOR = 1.0;
    public static final double MAJOR_ROAD_FACTOR = 1.6;
    public static final double PUSHING_FACTOR = 3.0;
    /** The longest stretch of pushing in one go when pushing is allowed. */
    public static final double MAX_PUSH_M = 50;

    /** k_grade = 1 + this × grade% when climbing. */
    public static final double DEFAULT_GRADE_PENALTY_PER_PERCENT = 0.15;

    // Barriers are a fixed delay, not a share of length: a kerb costs the same on a 5 m or a 50 m edge.
    public static final double KERB_PENALTY_M = 30;
    public static final double CYCLE_BARRIER_PENALTY_M = 20;

    private final boolean allowPushing;

    /**
     * @param allowPushing whether footways without bicycle information may be used, with the
     *                     pushing penalty; {@code false} is the "strict" mode
     */
    protected BikeProfile(boolean allowPushing) {
        this.allowPushing = allowPushing;
    }

    public boolean allowsPushing() {
        return allowPushing;
    }

    /** Edges no bike may ever use: stairs, motorways and ways closed to bicycles. */
    public static boolean isForbiddenForAllBikes(Edge edge) {
        return edge.wayType() == WayType.STEPS
                || edge.wayType() == WayType.MOTORWAY
                || edge.bikeAccess() == BikeAccess.NO;
    }

    /** A footway with no bicycle tag outside a park: the rider has to walk the bike. */
    public static boolean requiresPushing(Edge edge) {
        return edge.wayType() == WayType.FOOTWAY
                && edge.bikeAccess() == BikeAccess.UNKNOWN
                && !edge.inPark();
    }

    @Override
    public final boolean isPushing(Edge edge) {
        return requiresPushing(edge);
    }

    @Override
    public final double maxPushM() {
        return MAX_PUSH_M;
    }

    @Override
    public final boolean isTraversable(Edge edge) {
        if (isForbiddenForAllBikes(edge)) {
            return false;
        }
        if (requiresPushing(edge) && !allowPushing) {
            return false;
        }
        return allows(edge);
    }

    /** Extra restrictions of a specific profile. Only called for edges that pass the shared rules. */
    protected boolean allows(Edge edge) {
        return true;
    }

    @Override
    public double edgeCost(Edge edge) {
        return edge.lengthM()
                * surfaceFactor(edge.surface())
                * infrastructureFactor(edge)
                * gradeFactor(edge.grade())
                + barrierPenaltyM(edge.barrier());
    }

    /** k_surface. Must be at least 1.0, or {@link #minCostPerMetre()} has to be overridden. */
    protected abstract double surfaceFactor(Surface surface);

    /** k_infrastructure. Must not go below {@link #CYCLEWAY_FACTOR}, or {@link #minCostPerMetre()} has to be overridden. */
    protected double infrastructureFactor(Edge edge) {
        if (edge.wayType() == WayType.CYCLEWAY || edge.bikeAccess() == BikeAccess.DESIGNATED || edge.bikeLane()) {
            return CYCLEWAY_FACTOR;
        }
        if (requiresPushing(edge)) {
            return PUSHING_FACTOR;
        }
        if (edge.inPark() || (isOffRoad(edge.wayType()) && edge.bikeAccess() == BikeAccess.YES)) {
            return BIKE_PATH_FACTOR;
        }
        if (edge.wayType() == WayType.MAJOR_ROAD) {
            return MAJOR_ROAD_FACTOR;
        }
        return QUIET_STREET_FACTOR;
    }

    /** k_grade: climbing costs more, descending costs nothing extra. */
    protected double gradeFactor(double grade) {
        return grade > 0 ? 1 + gradePenaltyPerPercent() * grade : 1.0;
    }

    protected double gradePenaltyPerPercent() {
        return DEFAULT_GRADE_PENALTY_PER_PERCENT;
    }

    protected double barrierPenaltyM(Barrier barrier) {
        return switch (barrier) {
            case NONE -> 0;
            case KERB -> KERB_PENALTY_M;
            case CYCLE_BARRIER -> CYCLE_BARRIER_PENALTY_M;
        };
    }

    /** Cheapest infrastructure factor times cheapest surface factor; grade and barriers only add cost. */
    @Override
    public double minCostPerMetre() {
        double cheapestSurface = Arrays.stream(Surface.values())
                .mapToDouble(this::surfaceFactor)
                .min()
                .orElseThrow();
        return CYCLEWAY_FACTOR * cheapestSurface;
    }

    protected static boolean isOffRoad(WayType wayType) {
        return wayType == WayType.PATH || wayType == WayType.FOOTWAY || wayType == WayType.TRACK;
    }

    @Override
    public String toString() {
        return name() + (allowPushing ? "" : " (strict)");
    }
}
