package bg.veloroute.backend.preset;

import bg.veloroute.backend.graph.RoadNetwork;
import bg.veloroute.backend.routing.BikeType;
import bg.veloroute.backend.routing.LatLon;
import bg.veloroute.backend.routing.RouteResult;
import bg.veloroute.core.profile.RoutingProfile;
import bg.veloroute.core.routing.Route;

import java.util.List;
import java.util.Locale;

/**
 * Routes a preset through its waypoints. Presets are routed as the API routes by default: short
 * pushing (≤ 50 m on a footway) is allowed, stairs never are.
 */
public final class PresetRouting {

    public static final boolean PUSHING = true;

    /** A preset shorter than this is a mistake in its waypoints (e.g. all on the same corner). */
    static final double MIN_LENGTH_M = 100;

    private PresetRouting() {
    }

    /**
     * @throws PresetRoutingException if a waypoint is off the map, a leg has no route, the route is
     *                                too short, or it pushes longer than the limit in one go
     */
    public static RouteResult route(RoadNetwork network, String name, BikeType bike, List<LatLon> waypoints) {
        for (LatLon point : waypoints) {
            if (!network.area().contains(point.lat(), point.lon())) {
                throw new PresetRoutingException(name + ": waypoint " + point.lat() + "," + point.lon()
                        + " is outside the map");
            }
        }
        RoutingProfile profile = bike.profile(PUSHING);
        List<double[]> points = waypoints.stream().map(p -> new double[] {p.lat(), p.lon()}).toList();
        Route route = network.router().routeVia(points, profile)
                .orElseThrow(() -> new PresetRoutingException(name + ": no " + bike.apiName()
                        + " route through the waypoints"));
        if (route.distanceM() < MIN_LENGTH_M) {
            throw new PresetRoutingException(name + ": the route is only " + Math.round(route.distanceM())
                    + " m long; are the waypoints right?");
        }
        // The search keeps to the limit within each leg; a waypoint between two footways could double it.
        double pushed = route.longestStretchM(profile::isPushing);
        if (pushed > profile.maxPushM()) {
            throw new PresetRoutingException(String.format(Locale.ROOT,
                    "%s: the bike is pushed %.0f m in one go (at most %.0f); move a waypoint onto a street",
                    name, pushed, profile.maxPushM()));
        }
        return new RouteResult(route, profile, bike, PUSHING);
    }
}
