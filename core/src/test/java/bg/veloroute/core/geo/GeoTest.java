package bg.veloroute.core.geo;

import bg.veloroute.core.TestGeo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GeoTest {

    @Test
    void oneDegreeOfLatitudeIsAbout111Km() {
        assertEquals(111_195, Geo.haversineM(42, 23, 43, 23), 1);
    }

    @Test
    void distanceIsSymmetricAndZeroForSamePoint() {
        double there = Geo.haversineM(42.6977, 23.3219, 42.6505, 23.3100);
        double back = Geo.haversineM(42.6505, 23.3100, 42.6977, 23.3219);
        assertEquals(there, back, 1e-9);
        assertEquals(0, Geo.haversineM(42.6977, 23.3219, 42.6977, 23.3219), 1e-9);
    }

    @Test
    void pointBesideSegmentMeasuresPerpendicularDistance() {
        // Segment 200 m long running east; point 10 m north of its middle.
        double d = Geo.pointToSegmentM(TestGeo.lat(10), TestGeo.lon(100),
                TestGeo.lat(0), TestGeo.lon(0), TestGeo.lat(0), TestGeo.lon(200));
        assertEquals(10, d, 0.05);
    }

    @Test
    void pointPastTheEndMeasuresToTheEndpoint() {
        double d = Geo.pointToSegmentM(TestGeo.lat(0), TestGeo.lon(230),
                TestGeo.lat(0), TestGeo.lon(0), TestGeo.lat(0), TestGeo.lon(200));
        assertEquals(30, d, 0.05);
    }

    @Test
    void degenerateSegmentIsAPoint() {
        double d = Geo.pointToSegmentM(TestGeo.lat(30), TestGeo.lon(40),
                TestGeo.lat(0), TestGeo.lon(0), TestGeo.lat(0), TestGeo.lon(0));
        assertEquals(50, d, 0.05);
    }
}
