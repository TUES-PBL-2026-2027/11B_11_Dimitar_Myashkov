package bg.veloroute.importer;

import bg.veloroute.core.graph.Barrier;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.importer.dem.ElevationModel;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static bg.veloroute.importer.TestOsm.lat;
import static bg.veloroute.importer.TestOsm.lon;
import static bg.veloroute.importer.TestOsm.northM;
import static bg.veloroute.importer.TestOsm.outer;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GraphBuilderTest {

    private static final ElevationModel FLAT = (lat, lon) -> 600;
    /** A 1 km square around the test origin. */
    private static final BoundingBox AREA = new BoundingBox(lat(-1000), lon(-1000), lat(1000), lon(1000));

    private static Graph build(TestOsm osm) throws IOException {
        return build(osm, FLAT);
    }

    private static Graph build(TestOsm osm, ElevationModel dem) throws IOException {
        return new GraphBuilder(dem, AREA, 1).build(osm).graph();
    }

    private static Optional<Edge> edge(Graph graph, long from, long to) {
        Node node = graph.node(from).orElseThrow();
        return graph.neighbours(node).stream().filter(e -> e.to().id() == to).findFirst();
    }

    /** Nodes 1, 2, 3 in a line going east, 100 m apart. */
    private static TestOsm line(String wayTags) {
        return new TestOsm()
                .node(1, 0, 0).node(2, 0, 100).node(3, 0, 200)
                .way(10, wayTags, 1, 2, 3);
    }

    @Test
    void twoWayStreetGivesEdgesInBothDirections() throws IOException {
        Graph graph = build(line("highway=residential"));

        assertEquals(3, graph.nodeCount());
        assertEquals(4, graph.edgeCount());
        Edge e = edge(graph, 1, 2).orElseThrow();
        assertEquals(100, e.lengthM(), 0.5);
        assertEquals(WayType.RESIDENTIAL, e.wayType());
        assertEquals(0, e.grade(), 1e-9);
        assertTrue(edge(graph, 2, 1).isPresent());
    }

    @Test
    void oneWayStreetsOnlyGoOneWay() throws IOException {
        Graph forward = build(line("highway=residential;oneway=yes"));
        assertTrue(edge(forward, 1, 2).isPresent());
        assertTrue(edge(forward, 2, 1).isEmpty());

        Graph backward = build(line("highway=residential;oneway=-1"));
        assertTrue(edge(backward, 1, 2).isEmpty());
        assertTrue(edge(backward, 2, 1).isPresent());

        Graph contraflow = build(line("highway=residential;oneway=yes;oneway:bicycle=no"));
        assertTrue(edge(contraflow, 2, 1).isPresent());
    }

    @Test
    void keepsStepsButIgnoresWaysThatAreNotRoads() throws IOException {
        TestOsm osm = line("highway=steps")
                .node(4, 50, 0).node(5, 50, 100)
                .way(11, "building=yes", 4, 5);
        Graph graph = build(osm);

        assertEquals(WayType.STEPS, edge(graph, 1, 2).orElseThrow().wayType());
        assertTrue(graph.node(4).isEmpty(), "building outline is not a road");
    }

    @Test
    void cutsWaysAtTheEdgeOfTheArea() throws IOException {
        TestOsm osm = new TestOsm()
                .node(1, 0, 0).node(2, 0, 100).node(3, 5000, 100) // node 3 is 5 km north, outside
                .way(10, "highway=residential", 1, 2, 3);
        Graph graph = build(osm);

        assertEquals(2, graph.nodeCount());
        assertTrue(graph.node(3).isEmpty());
    }

    @Test
    void barrierIsOnTheEdgesThatEnterIt() throws IOException {
        TestOsm osm = new TestOsm()
                .node(1, 0, 0).node(2, 0, 100, "barrier=kerb").node(3, 0, 200)
                .way(10, "highway=footway", 1, 2, 3);
        Graph graph = build(osm);

        assertEquals(Barrier.KERB, edge(graph, 1, 2).orElseThrow().barrier());
        assertEquals(Barrier.KERB, edge(graph, 3, 2).orElseThrow().barrier());
        assertEquals(Barrier.NONE, edge(graph, 2, 3).orElseThrow().barrier());
        assertEquals(Barrier.NONE, edge(graph, 2, 1).orElseThrow().barrier());
    }

    @Test
    void gradeFollowsTheTerrain() throws IOException {
        ElevationModel northSlope = (lat, lon) -> 600 + northM(lat) * 0.05; // 5 % up towards the north
        TestOsm osm = new TestOsm();
        for (int i = 0; i <= 6; i++) {
            osm.node(i + 1, i * 50, 0);
        }
        osm.way(10, "highway=residential", 1, 2, 3, 4, 5, 6, 7);
        Graph graph = build(osm, northSlope);

        assertEquals(5, edge(graph, 3, 4).orElseThrow().grade(), 0.05);
        assertEquals(-5, edge(graph, 4, 3).orElseThrow().grade(), 0.05);
        assertEquals(600 + 100 * 0.05, graph.node(3).orElseThrow().elevation(), 0.05);
    }

    @Test
    void bridgeIgnoresTheValleyBelowIt() throws IOException {
        // A 30 m deep valley between 0 and 300 m north.
        ElevationModel valley = (lat, lon) -> {
            double n = northM(lat);
            return n <= 0 || n >= 300 ? 600 : 600 - 30 * Math.sin(Math.PI * n / 300);
        };
        TestOsm bridge = new TestOsm()
                .node(1, 0, 0).node(2, 100, 0).node(3, 200, 0).node(4, 300, 0)
                .way(10, "highway=residential;bridge=yes", 1, 2, 3, 4);
        TestOsm road = new TestOsm()
                .node(1, 0, 0).node(2, 100, 0).node(3, 200, 0).node(4, 300, 0)
                .way(10, "highway=residential", 1, 2, 3, 4);

        Graph overBridge = build(bridge, valley);
        Graph throughValley = build(road, valley);

        for (long from = 1; from <= 3; from++) {
            assertEquals(0, edge(overBridge, from, from + 1).orElseThrow().grade(), 0.1);
        }
        assertEquals(overBridge.node(1).orElseThrow().elevation(), overBridge.node(2).orElseThrow().elevation(), 0.1);
        assertTrue(edge(throughValley, 1, 2).orElseThrow().grade() < -5, "the road dips into the valley");
    }

    @Test
    void pathsInsideAClosedParkWayAreInThePark() throws IOException {
        TestOsm osm = new TestOsm()
                .node(100, 0, 0).node(101, 0, 200).node(102, 200, 200).node(103, 200, 0)
                .way(50, "leisure=park", 100, 101, 102, 103, 100)
                .node(1, 50, 50).node(2, 150, 50).node(3, 300, 50)
                .way(10, "highway=footway", 1, 2, 3);
        Graph graph = build(osm);

        assertTrue(edge(graph, 1, 2).orElseThrow().inPark());
        assertFalse(edge(graph, 2, 3).orElseThrow().inPark(), "midpoint at 225 m north is outside the park");
    }

    @Test
    void pathsInsideAMultipolygonParkAreInThePark() throws IOException {
        // The park outline is drawn as two halves; the second one points the "wrong" way.
        TestOsm osm = new TestOsm()
                .node(100, 0, 0).node(101, 0, 200).node(102, 200, 200).node(103, 200, 0)
                .way(50, "", 100, 101, 102)
                .way(51, "", 100, 103, 102)
                .relation(60, "type=multipolygon;leisure=park", outer(50), outer(51))
                .node(1, 50, 50).node(2, 150, 50)
                .way(10, "highway=footway", 1, 2);
        Graph graph = build(osm);

        assertTrue(edge(graph, 1, 2).orElseThrow().inPark());
    }

    @Test
    void dropsSmallFragmentsThatAreNotConnectedToTheNetwork() throws IOException {
        TestOsm osm = new TestOsm();
        for (int i = 0; i < 6; i++) {
            osm.node(i + 1, 0, i * 50);
        }
        osm.way(10, "highway=residential", 1, 2, 3, 4, 5, 6)
                .node(20, 500, 500).node(21, 500, 550)
                .way(11, "highway=footway", 20, 21);

        ImportResult result = new GraphBuilder(FLAT, AREA, 5).build(osm);

        assertEquals(6, result.graph().nodeCount());
        assertTrue(result.graph().node(20).isEmpty());
        assertEquals(2, result.stats().droppedNodes());
    }

    @Test
    void rejectsUnsortedInput() {
        TestOsm osm = line("highway=residential").lateNode(9, 0, 300);
        assertThrows(IllegalStateException.class, () -> build(osm));
    }

    @Test
    void reportsWhatItBuilt() throws IOException {
        ImportResult result = new GraphBuilder(FLAT, AREA, 1).build(line("highway=residential"));
        assertEquals(1, result.stats().routableWays());
        assertEquals(3, result.stats().nodes());
        assertEquals(4, result.stats().edges());
        assertEquals(List.of(), result.graph().nearestNode(lat(0), lon(0)).stream()
                .filter(n -> n.id() != 1).toList());
    }
}
