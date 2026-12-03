package bg.veloroute.core.graph;

import org.junit.jupiter.api.Test;

import static bg.veloroute.core.TestGeo.lat;
import static bg.veloroute.core.TestGeo.lon;
import static bg.veloroute.core.TestGeo.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GraphTest {

    private final Node a = node(1, 0, 0, 600);
    private final Node b = node(2, 0, 100, 605);
    private final Node c = node(3, 100, 100, 600);

    @Test
    void twoWayEdgeIsStoredInBothDirections() {
        Graph graph = Graph.builder()
                .addTwoWay(Edge.between(a, b).build())
                .addEdge(Edge.between(b, c).build())
                .build();

        assertEquals(3, graph.nodeCount());
        assertEquals(3, graph.edgeCount());
        assertEquals(1, graph.neighbours(a).size());
        assertEquals(2, graph.neighbours(b).size());
        assertTrue(graph.neighbours(c).isEmpty(), "b→c is one-way");
    }

    @Test
    void reversedEdgeNegatesGrade() {
        Edge up = Edge.between(a, b).build();
        assertEquals(5.0, up.grade(), 0.05);
        assertEquals(-up.grade(), up.reversed().grade());
        assertEquals(a, up.reversed().to());
    }

    @Test
    void builderComputesLengthFromCoordinates() {
        assertEquals(100, Edge.between(a, b).build().lengthM(), 0.1);
    }

    @Test
    void nearestNodeFindsTheClosestNodeWithEdges() {
        Node isolated = node(9, 0, 10);
        Graph graph = Graph.builder()
                .addNode(isolated)
                .addTwoWay(Edge.between(a, b).build())
                .addTwoWay(Edge.between(b, c).build())
                .build();

        assertEquals(a, graph.nearestNode(lat(0), lon(9)).orElseThrow(), "isolated node is skipped");
        assertEquals(b, graph.nearestNode(lat(10), lon(90)).orElseThrow());
        assertEquals(c, graph.nearestNode(lat(130), lon(110)).orElseThrow());
    }

    @Test
    void nearestNodeWorksFromFarAway() {
        Graph graph = Graph.builder().addTwoWay(Edge.between(a, b).build()).build();
        assertEquals(b, graph.nearestNode(lat(0), lon(25_000)).orElseThrow());
    }

    @Test
    void nearestNodeOfEmptyGraphIsEmpty() {
        assertTrue(Graph.builder().build().nearestNode(42.7, 23.3).isEmpty());
    }

    @Test
    void differentNodesWithSameIdAreRejected() {
        Graph.Builder builder = Graph.builder().addNode(a);
        assertThrows(IllegalArgumentException.class, () -> builder.addNode(node(1, 50, 50)));
    }
}
