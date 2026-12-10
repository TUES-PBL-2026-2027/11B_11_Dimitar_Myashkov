package bg.veloroute.core.geo;

/** Distance helpers on the WGS 84 sphere approximation. */
public final class Geo {

    /** Mean Earth radius in metres. */
    public static final double EARTH_RADIUS_M = 6_371_008.8;

    /** Metres per degree of latitude (and of longitude at the equator). */
    public static final double METRES_PER_DEGREE = Math.PI * EARTH_RADIUS_M / 180.0;

    private Geo() {
    }

    /** Great-circle distance between two points, in metres (haversine formula). */
    public static double haversineM(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double sinLat = Math.sin(dLat / 2);
        double sinLon = Math.sin(dLon / 2);
        double a = sinLat * sinLat
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * sinLon * sinLon;
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    /**
     * The point {@code northM} metres north and {@code eastM} metres east of a point, as
     * {@code {lat, lon}}. A flat approximation, accurate over a few kilometres.
     */
    public static double[] offset(double lat, double lon, double northM, double eastM) {
        return new double[]{
                lat + northM / METRES_PER_DEGREE,
                lon + eastM / (METRES_PER_DEGREE * Math.cos(Math.toRadians(lat)))};
    }

    /**
     * Shortest distance from point P to segment AB, in metres. Uses a local flat projection
     * around P, which is accurate for the short segments of a road graph.
     */
    public static double pointToSegmentM(double lat, double lon,
                                         double aLat, double aLon,
                                         double bLat, double bLon) {
        double xScale = Math.cos(Math.toRadians(lat)) * METRES_PER_DEGREE;
        double ax = (aLon - lon) * xScale;
        double ay = (aLat - lat) * METRES_PER_DEGREE;
        double bx = (bLon - lon) * xScale;
        double by = (bLat - lat) * METRES_PER_DEGREE;

        double dx = bx - ax;
        double dy = by - ay;
        double lengthSquared = dx * dx + dy * dy;
        double t = lengthSquared == 0 ? 0 : -(ax * dx + ay * dy) / lengthSquared;
        t = Math.max(0, Math.min(1, t));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }
}
