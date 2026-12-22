package bg.veloroute.backend.routing;

import java.util.List;

/**
 * A route as a GeoJSON Feature: the line (lon, lat, elevation) and its statistics as properties.
 * Map libraries (MapLibre, Leaflet) can draw it as it is.
 */
public record RouteFeature(String type, LineString geometry, Properties properties) {

    public RouteFeature(LineString geometry, Properties properties) {
        this("Feature", geometry, properties);
    }

    /** GeoJSON LineString; each position is [lon, lat] or [lon, lat, elevation]. */
    public record LineString(String type, List<double[]> coordinates) {

        public LineString(List<double[]> coordinates) {
            this("LineString", coordinates);
        }
    }

    /**
     * @param distanceM        length in metres
     * @param ascentM          total climb, metres (bumps under 3 m ignored)
     * @param descentM         total descent, metres
     * @param maxGrade         steepest climb, percent
     * @param unevenShare      share of length on non-asphalt surfaces, 0…1
     * @param bikeInfraShare   share of length on cycleways, bike lanes and park paths, 0…1
     * @param pushingM         metres where the bike is pushed (footways), 0 in strict mode
     * @param difficulty       EASY, MEDIUM or HARD
     * @param difficultyScore  the score S the difficulty comes from
     * @param elevationProfile [distance from start m, elevation m] pairs, for the elevation chart
     * @param trip             trip details, only for routes from {@code /api/trip}
     */
    public record Properties(String profile,
                             boolean pushing,
                             double distanceM,
                             double ascentM,
                             double descentM,
                             double maxGrade,
                             double unevenShare,
                             double bikeInfraShare,
                             double pushingM,
                             String difficulty,
                             double difficultyScore,
                             List<double[]> elevationProfile,
                             TripDetails trip) {
    }

    /**
     * @param targetM     the length asked for
     * @param lengthError (length − target) / target
     * @param climbPerKm  metres of climb per kilometre; what hilliness is judged by
     * @param viaPoints   the points the trip was routed through, [lon, lat]
     */
    public record TripDetails(String mode, double targetM, double lengthError, double climbPerKm,
                              String hills, List<double[]> viaPoints) {
    }
}
