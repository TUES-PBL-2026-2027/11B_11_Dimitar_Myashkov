package bg.veloroute.core.graph;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;

import static bg.veloroute.core.TestGeo.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GraphFileTest {

    @Test
    void writeThenReadGivesTheSameGraph(@TempDir Path dir) throws IOException {
        Node a = node(1, 0, 0, 600);
        Node b = node(2, 0, 100, 604);
        Node c = new Node(3, 42.70, 23.33); // no elevation
        Graph original = Graph.builder()
                .addTwoWay(Edge.between(a, b)
                        .wayType(WayType.FOOTWAY).surface(Surface.SETT).bikeAccess(BikeAccess.YES)
                        .inPark(true).barrier(Barrier.KERB).build())
                .addEdge(Edge.between(b, c).wayType(WayType.MAJOR_ROAD).bikeLane(true).build())
                .addNode(node(4, 500, 500))
                .build();

        Path file = dir.resolve("graph.bin");
        GraphFile.write(original, file);
        Graph copy = GraphFile.read(file);

        assertEquals(Set.copyOf(original.nodes()), Set.copyOf(copy.nodes()));
        assertEquals(original.edges().collect(Collectors.toSet()), copy.edges().collect(Collectors.toSet()));
        assertEquals(original.edgeCount(), copy.edgeCount());
    }

    @Test
    void rejectsFilesThatAreNotGraphs() {
        byte[] garbage = "hello, world".getBytes();
        assertThrows(IOException.class, () -> GraphFile.read(new ByteArrayInputStream(garbage)));
    }
}
