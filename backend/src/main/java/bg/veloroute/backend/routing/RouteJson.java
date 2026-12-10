package bg.veloroute.backend.routing;

import bg.veloroute.core.difficulty.DifficultyCalculator;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.profile.RoutingProfile;
import bg.veloroute.core.routing.ElevationPoint;
import bg.veloroute.core.routing.Route;
import bg.veloroute.core.routing.RouteStats;
import bg.veloroute.core.routing.Trip;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Turns core routes and trips into the API's GeoJSON records. */
@Component
public class RouteJson {

    private final DifficultyCalculator difficulty = new DifficultyCalculator();

    public RouteFeature feature(RouteResult result) {
        return feature(result.route(), result.profile(), result.bike(), result.pushing(), null);
    }

    public TripCollection trips(TripRequest request, List<Trip> trips) {
        RoutingProfile profile = request.bike().profile(request.pushing());
        String hills = HillinessParam.apiName(request.hilliness());
        List<RouteFeature> features = trips.stream()
                .map(trip -> feature(trip.route(), profile, request.bike(), request.pushing(),
                        new RouteFeature.TripDetails(request.mode().name(), round(trip.targetM(), 1),
                                round(trip.lengthError(), 3), round(trip.climbPerKm(), 1), hills,
                                trip.viaPoints().stream().map(RouteJson::position2d).toList())))
                .toList();
        return new TripCollection(request.mode().name(), request.km(), hills, features);
    }

    private RouteFeature feature(Route route, RoutingProfile profile, BikeType bike, boolean pushing,
                                 RouteFeature.TripDetails trip) {
        List<double[]> coordinates = new ArrayList<>();
        for (Node node : route.nodes()) {
            coordinates.add(position(node));
        }
        if (coordinates.size() == 1) {
            coordinates.add(coordinates.getFirst()); // a LineString needs two positions
        }
        RouteStats stats = route.stats();
        double score = difficulty.score(stats);
        double pushingM = route.edges().stream().filter(profile::isPushing).mapToDouble(Edge::lengthM).sum();
        List<double[]> elevation = new ArrayList<>();
        for (ElevationPoint point : route.elevationProfile()) {
            elevation.add(new double[] {round(point.distanceM(), 1), round(point.elevationM(), 1)});
        }
        var properties = new RouteFeature.Properties(bike.apiName(), pushing,
                round(stats.distanceM(), 1), round(stats.ascentM(), 1), round(stats.descentM(), 1),
                round(stats.maxGrade(), 1), round(stats.unevenShare(), 3), round(stats.bikeInfraShare(), 3),
                round(pushingM, 1), difficulty.classify(score).name(), round(score, 1), elevation, trip);
        return new RouteFeature(new RouteFeature.LineString(coordinates), properties);
    }

    private static double[] position(Node node) {
        return node.hasElevation()
                ? new double[] {round(node.lon(), 6), round(node.lat(), 6), round(node.elevation(), 1)}
                : position2d(node);
    }

    private static double[] position2d(Node node) {
        return new double[] {round(node.lon(), 6), round(node.lat(), 6)};
    }

    static double round(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }
}
