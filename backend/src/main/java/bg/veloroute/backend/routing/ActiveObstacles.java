package bg.veloroute.backend.routing;

import bg.veloroute.core.obstacle.Obstacle;

import java.util.List;

/** Where the router learns about ACTIVE obstacles: those around the points a route or trip uses. */
@FunctionalInterface
public interface ActiveObstacles {

    /** No obstacles at all (unit tests). */
    ActiveObstacles NONE = (points, extraM) -> List.of();

    /**
     * @param points the route's points (start, destination, stop)
     * @param extraM how much farther than the usual margin the route may go, e.g. half a trip's length
     */
    List<Obstacle> around(List<LatLon> points, double extraM);
}
