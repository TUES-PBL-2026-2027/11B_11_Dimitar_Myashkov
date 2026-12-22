package bg.veloroute.backend;

import bg.veloroute.core.geo.Geo;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.WayType;

/**
 * A small hand-built map in Sofia for API tests: a {@value #SIZE} × {@value #SIZE} grid of quiet
 * streets {@value #BLOCK_M} m apart, rising 1 m per block to the north, plus
 * <ul>
 *   <li>a flight of stairs diagonally across the first block (a shortcut no bike may take), and</li>
 *   <li>a "trap" node east of the grid, reachable only by a one-way street leading away from it.</li>
 * </ul>
 */
public final class TestGraphs {

    public static final int SIZE = 15;
    public static final double BLOCK_M = 200;
    /** South-west corner of the grid (near НДК). */
    public static final double LAT0 = 42.68;
    public static final double LON0 = 23.31;

    private TestGraphs() {
    }

    public static Graph grid() {
        Graph.Builder builder = Graph.builder();
        Node[][] nodes = new Node[SIZE][SIZE];
        for (int row = 0; row < SIZE; row++) {
            for (int col = 0; col < SIZE; col++) {
                double[] p = point(row, col);
                nodes[row][col] = new Node(row * SIZE + col + 1L, p[0], p[1], 550 + row);
                builder.addNode(nodes[row][col]);
            }
        }
        for (int row = 0; row < SIZE; row++) {
            for (int col = 0; col < SIZE; col++) {
                if (col + 1 < SIZE) {
                    builder.addTwoWay(Edge.between(nodes[row][col], nodes[row][col + 1]).build());
                }
                if (row + 1 < SIZE) {
                    builder.addTwoWay(Edge.between(nodes[row][col], nodes[row + 1][col]).build());
                }
            }
        }
        builder.addTwoWay(Edge.between(nodes[0][0], nodes[1][1]).wayType(WayType.STEPS).build());
        double[] t = trap();
        Node trap = new Node(10_000, t[0], t[1], 550);
        builder.addNode(trap);
        builder.addEdge(Edge.between(trap, nodes[0][SIZE - 1]).build()); // one way, out of the trap only
        return builder.build();
    }

    /** {lat, lon} of a grid crossing. */
    public static double[] point(int row, int col) {
        return Geo.offset(LAT0, LON0, row * BLOCK_M, col * BLOCK_M);
    }

    /** {lat, lon} of the node that can be left but never reached. */
    public static double[] trap() {
        return Geo.offset(LAT0, LON0, 0, (SIZE - 1) * BLOCK_M + 150);
    }

    /** {@code lat,lon} as the API takes it. */
    public static String param(double[] point) {
        return point[0] + "," + point[1];
    }
}
