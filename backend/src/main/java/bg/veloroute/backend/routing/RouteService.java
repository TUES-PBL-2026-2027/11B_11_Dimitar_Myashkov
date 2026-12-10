package bg.veloroute.backend.routing;

import bg.veloroute.backend.graph.GraphService;
import bg.veloroute.backend.graph.RoadNetwork;
import bg.veloroute.core.profile.RoutingProfile;
import bg.veloroute.core.routing.Route;
import bg.veloroute.core.routing.Trip;
import org.springframework.stereotype.Service;

import java.util.List;

/** Routes and trips on the in-memory road graph. */
@Service
public class RouteService {

    private final GraphService graphService;

    public RouteService(GraphService graphService) {
        this.graphService = graphService;
    }

    public RouteResult route(RouteRequest request) {
        RoadNetwork network = graphService.require();
        requireOnMap(network, request.from(), "Start");
        requireOnMap(network, request.to(), "Destination");
        RoutingProfile profile = request.bike().profile(request.pushing());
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
        RoutingProfile profile = request.bike().profile(request.pushing());
        double targetM = request.km() * 1000;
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

    private static void requireOnMap(RoadNetwork network, LatLon point, String what) {
        if (!network.area().contains(point.lat(), point.lon())) {
            throw new OutsideMapException(what + " " + point.lat() + "," + point.lon()
                    + " is outside the map (VeloRoute covers Sofia).");
        }
    }
}
