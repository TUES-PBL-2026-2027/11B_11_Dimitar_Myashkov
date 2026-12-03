package bg.veloroute.core;

import bg.veloroute.core.geo.Geo;
import bg.veloroute.core.graph.Node;

/** Places test nodes by metres north and east of central Sofia, so test graphs are easy to read. */
public final class TestGeo {

    public static final double ORIGIN_LAT = 42.6977;
    public static final double ORIGIN_LON = 23.3219;

    private TestGeo() {
    }

    public static Node node(long id, double northM, double eastM) {
        return new Node(id, lat(northM), lon(eastM));
    }

    public static Node node(long id, double northM, double eastM, double elevation) {
        return new Node(id, lat(northM), lon(eastM), elevation);
    }

    public static double lat(double northM) {
        return ORIGIN_LAT + northM / Geo.METRES_PER_DEGREE;
    }

    public static double lon(double eastM) {
        return ORIGIN_LON + eastM / (Geo.METRES_PER_DEGREE * Math.cos(Math.toRadians(ORIGIN_LAT)));
    }
}
