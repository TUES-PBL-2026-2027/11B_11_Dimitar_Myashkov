package bg.veloroute.core.graph;

import bg.veloroute.core.geo.Geo;

/**
 * A point of the road graph: a junction or a point along a way.
 *
 * @param id        OpenStreetMap node id
 * @param lat       latitude, WGS 84
 * @param lon       longitude, WGS 84
 * @param elevation elevation in metres from the DEM (smoothed), or {@code NaN} if unknown
 */
public record Node(long id, double lat, double lon, double elevation) {

    public Node {
        if (!Double.isFinite(lat) || lat < -90 || lat > 90) {
            throw new IllegalArgumentException("Invalid latitude " + lat + " for node " + id);
        }
        if (!Double.isFinite(lon) || lon < -180 || lon > 180) {
            throw new IllegalArgumentException("Invalid longitude " + lon + " for node " + id);
        }
    }

    /** A node without elevation data. */
    public Node(long id, double lat, double lon) {
        this(id, lat, lon, Double.NaN);
    }

    public boolean hasElevation() {
        return !Double.isNaN(elevation);
    }

    /** Straight-line distance to another node, in metres. */
    public double distanceM(Node other) {
        return Geo.haversineM(lat, lon, other.lat, other.lon);
    }
}
