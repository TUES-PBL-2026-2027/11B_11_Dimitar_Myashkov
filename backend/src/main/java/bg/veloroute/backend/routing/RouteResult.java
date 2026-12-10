package bg.veloroute.backend.routing;

import bg.veloroute.core.profile.RoutingProfile;
import bg.veloroute.core.routing.Route;

/** A computed route with the profile it was computed for (needed to tell where it pushes). */
public record RouteResult(Route route, RoutingProfile profile, BikeType bike, boolean pushing) {
}
