package bg.veloroute.backend.routing;

import bg.veloroute.backend.graph.GraphService;
import bg.veloroute.backend.graph.RoadNetwork;
import bg.veloroute.core.obstacle.Obstacle;
import bg.veloroute.core.profile.RoutingProfile;
import bg.veloroute.core.routing.Route;
import bg.veloroute.core.routing.Trip;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/** Routes and trips on the in-memory road graph. */
@Service
public class RouteService {

    private final GraphService graphService;
    private final ActiveObstacles obstacles;

    public RouteService(GraphService graphService, ActiveObstacles obstacles) {
        this.graphService = graphService;
        this.obstacles = obstacles;
    }

    public RouteResult route(RouteRequest request) {
        RoadNetwork network = graphService.require();
        requireOnMap(network, request.from(), "Start");
        requireOnMap(network, request.to(), "Destination");
        RoutingProfile profile = avoidingObstacles(request.bike().profile(request.pushing()),
                List.of(request.from(), request.to()), 0);
        Route route = network.router()
                .route(request.from().lat(), request.from().lon(), request.to().lat(), request.to().lon(), profile)
                .orElseThrow(() -> new NoRouteException(
                        "No " + request.bike().apiName() + " route between these points.", !request.pushing()));
        return new RouteResult(route, profile, request.bike(), request.pushing());
    }

    /** Up to {@link bg.veloroute.core.routing.TripPlanner#MAX_ALTERNATIVES} trips, best first. */
    public List<Trip> trip(TripRequest request) {
        RoadNetwork network = graphService.require();
        requireOnMap(network, request.from(), "Start");
        if (request.to() != null) {
            requireOnMap(network, request.to(), "Destination");
        }
        if (request.stop() != null) {
            requireOnMap(network, request.stop(), "Stop");
        }
        double targetM = request.km() * 1000;
        List<LatLon> points = Stream.of(request.from(), request.to(), request.stop()).filter(Objects::nonNull).toList();
        // A trip can wander about half its length away from its points.
        RoutingProfile profile = avoidingObstacles(request.bike().profile(request.pushing()), points, targetM / 2);
        var planner = network.tripPlanner();
        LatLon a = request.from();
        List<Trip> trips = switch (request.mode()) {
            case A_TO_B -> planner.aToB(a.lat(), a.lon(), request.to().lat(), request.to().lon(),
                    targetM, request.hilliness(), profile);
            case ROUND_TRIP -> planner.roundTrip(a.lat(), a.lon(), request.stop().lat(), request.stop().lon(),
                    targetM, request.hilliness(), profile);
            case LOOP -> planner.loop(a.lat(), a.lon(), targetM, request.hilliness(), profile);
        };
        if (trips.isEmpty()) {
            throw new NoRouteException("No trip of about " + request.km() + " km found from this point.",
                    !request.pushing());
        }
        return trips;
    }

    /** The profile, made to keep clear of the ACTIVE obstacles the route could come near. */
    private RoutingProfile avoidingObstacles(RoutingProfile profile, List<LatLon> points, double extraM) {
        List<Obstacle> active = obstacles.around(points, extraM);
        return active.isEmpty() ? profile : profile.avoiding(active);
    }

    private static void requireOnMap(RoadNetwork network, LatLon point, String what) {
        if (!network.area().contains(point.lat(), point.lon())) {
            throw new OutsideMapException(what + " " + point.lat() + "," + point.lon()
                    + " is outside the map (VeloRoute covers Sofia).");
        }
    }
}
