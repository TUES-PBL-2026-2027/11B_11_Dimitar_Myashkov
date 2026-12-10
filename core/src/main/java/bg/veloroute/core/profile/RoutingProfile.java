package bg.veloroute.core.profile;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.obstacle.Obstacle;

import java.util.Collection;

/**
 * Rules for one kind of bicycle: which edges it can use and how much each one costs.
 * The path finder only talks to this interface, so a new bike type is a new class (Strategy pattern).
 */
public interface RoutingProfile {

    /** Short identifier used in the API, e.g. {@code "city"}. */
    String name();

    /** Whether the bike can use this edge at all. */
    boolean isTraversable(Edge edge);

    /** Cost of a traversable edge. Higher means less attractive; never below {@code minCostPerMetre() × length}. */
    double edgeCost(Edge edge);

    /**
     * A lower bound on cost per metre of straight-line distance. A* multiplies the remaining
     * distance by this value, so it must never be larger than the cheapest real edge, or routes
     * stop being optimal.
     */
    double minCostPerMetre();

    /** Whether using this edge means walking the bike; such edges count towards {@link #maxPushM()}. */
    default boolean isPushing(Edge edge) {
        return false;
    }

    /**
     * The longest stretch of pushing allowed in one go, in metres: riding any edge starts the count
     * again. The path finder enforces it. Infinite means no limit.
     */
    default double maxPushM() {
        return Double.POSITIVE_INFINITY;
    }

    /** This profile, with every edge near an active obstacle made impassable. */
    default RoutingProfile avoiding(Collection<Obstacle> obstacles) {
        return new ObstacleAwareProfile(this, obstacles);
    }

    /**
     * The profile without per-request additions such as obstacles. Data computed once per profile
     * (like the router's main network) is computed for this profile and shared between requests.
     */
    default RoutingProfile withoutObstacles() {
        return this;
    }
}
