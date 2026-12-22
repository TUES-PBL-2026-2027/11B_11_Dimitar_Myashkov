package bg.veloroute.backend.routing;

import java.util.List;

/** Trip alternatives as a GeoJSON FeatureCollection, best first. */
public record TripCollection(String type, String mode, double targetKm, String hills, List<RouteFeature> features) {

    public TripCollection(String mode, double targetKm, String hills, List<RouteFeature> features) {
        this("FeatureCollection", mode, targetKm, hills, features);
    }
}
