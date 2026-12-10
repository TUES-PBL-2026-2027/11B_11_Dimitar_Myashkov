package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.Surface;
import bg.veloroute.core.graph.WayType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static bg.veloroute.core.TestGeo.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteTest {

    // 100 m cycleway climbing 5 m, then 200 m of gravel descending 4 m.
    private final Node a = node(1, 0, 0, 600);
    private final Node b = node(2, 0, 100, 605);
    private final Node c = node(3, 0, 300, 601);
    private final Route route = new Route(a, List.of(
            Edge.between(a, b).lengthM(100).wayType(WayType.CYCLEWAY).build(),
            Edge.between(b, c).lengthM(200).surface(Surface.GRAVEL).build()));

    @Test
    void computesStatistics() {
        RouteStats stats = route.stats();
        assertEquals(300, stats.distanceM(), 1e-9);
        assertEquals(5, stats.ascentM(), 1e-9);
        assertEquals(4, stats.descentM(), 1e-9);
        assertEquals(5, stats.maxGrade(), 1e-9);
        assertEquals(1.0 / 3, stats.bikeInfraShare(), 1e-9);
        assertEquals(2.0 / 3, stats.unevenShare(), 1e-9);
    }

    @Test
    void smallBumpsAreNotCountedAsClimb() {
        // 40 edges of 10 m that go up and down 1 m in turn, then a real 6 m climb over 60 m.
        List<Edge> edges = new java.util.ArrayList<>();
        Node current = a;
        for (int i = 0; i < 40; i++) {
            Node next = node(100 + i, 0, 10 * (i + 1), 600);
            edges.add(Edge.between(current, next).lengthM(10).grade(i % 2 == 0 ? 10 : -10).build());
            current = next;
        }
        Node top = node(200, 0, 460, 606);
        edges.add(Edge.between(current, top).lengthM(60).grade(10).build());

        Route bumpy = new Route(a, edges);

        assertEquals(6, bumpy.ascentM(), 1e-9);
        assertEquals(0, bumpy.descentM(), 1e-9);
    }

    @Test
    void climbMinusDescentIsTheNetChange() {
        // Up 2 m: below the threshold, but it is all that happens, so it still counts.
        Route small = new Route(a, List.of(Edge.between(a, b).lengthM(100).grade(2).build()));
        assertEquals(2, small.ascentM(), 1e-9);
        assertEquals(0, small.descentM(), 1e-9);
    }

    @Test
    void downhillOnlyRouteHasZeroMaxGrade() {
        Route down = new Route(b, List.of(Edge.between(b, a).build())); // 605 m → 600 m
        assertEquals(0, down.maxGrade());
    }

    @Test
    void elevationProfileFollowsDistance() {
        assertEquals(List.of(
                new ElevationPoint(0, 600),
                new ElevationPoint(100, 605),
                new ElevationPoint(300, 601)), route.elevationProfile());
    }

    @Test
    void rejectsDisconnectedEdges() {
        Edge ab = Edge.between(a, b).build();
        Edge ac = Edge.between(a, c).build();
        assertThrows(IllegalArgumentException.class, () -> new Route(a, List.of(ab, ac)));
    }

    @Test
    void geoJsonIsALineStringWithLonLatElevation() {
        String json = route.toGeoJson();
        assertTrue(json.startsWith("{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\""));
        assertTrue(json.contains(String.format(java.util.Locale.ROOT, "[%.6f,%.6f,600.0]", a.lon(), a.lat())));
        assertTrue(json.contains("\"distanceM\":300.0"));
        assertFalse(json.contains("NaN"));
    }

    @Test
    void geoJsonOfEmptyRouteStillHasTwoPositions() {
        String json = new Route(a, List.of()).toGeoJson();
        assertEquals(2, json.split("\\[").length - 2); // "coordinates":[ + two positions
    }

    @Test
    void gpxHasOneTrackPointPerNodeAndEscapesTheName() {
        String gpx = route.toGpx("Южен парк & <Борисова>");
        assertEquals(3, gpx.split("<trkpt ").length - 1);
        assertTrue(gpx.contains("<name>Южен парк &amp; &lt;Борисова&gt;</name>"));
        assertTrue(gpx.contains("<ele>605.0</ele>"));
    }
}
