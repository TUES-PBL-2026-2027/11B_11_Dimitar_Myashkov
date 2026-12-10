package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Node;

import java.util.List;
import java.util.Objects;

/**
 * One planned trip: the route, the via points the planner chose to reach the wanted length, and
 * how well it matches the request.
 *
 * @param route     the whole trip, from start to end
 * @param viaPoints the extra points it was routed through (not the start, stop or end)
 * @param targetM   the length the rider asked for, in metres
 */
public record Trip(Route route, List<Node> viaPoints, double targetM) {

    public Trip {
        Objects.requireNonNull(route, "route");
        viaPoints = List.copyOf(viaPoints);
    }

    public double lengthM() {
        return route.distanceM();
    }

    /** Relative difference from the wanted length: +0.08 means 8 % longer. */
    public double lengthError() {
        return (lengthM() - targetM) / targetM;
    }

    public boolean withinTolerance() {
        return Math.abs(lengthError()) <= TripPlanner.LENGTH_TOLERANCE;
    }

    /** Metres of climb per kilometre. */
    public double climbPerKm() {
        return lengthM() == 0 ? 0 : route.ascentM() / (lengthM() / 1000);
    }
}
