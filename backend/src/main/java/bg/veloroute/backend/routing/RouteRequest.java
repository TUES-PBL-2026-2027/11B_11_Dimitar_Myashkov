package bg.veloroute.backend.routing;

import java.util.Objects;

/** What to route: two points, a bike profile and whether short pushing on footways is allowed. */
public record RouteRequest(LatLon from, LatLon to, BikeType bike, boolean pushing) {

    public RouteRequest {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(bike, "bike");
    }
}
