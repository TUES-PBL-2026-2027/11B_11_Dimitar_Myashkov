package bg.veloroute.backend.graph;

import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;

/** The bounding box of the graph's nodes; points outside it are not on the map. */
public record MapArea(double south, double west, double north, double east) {

    /** Points this far outside the outermost nodes still count (about 500 m). */
    static final double MARGIN_DEG = 0.005;

    public static MapArea of(Graph graph) {
        double south = Double.POSITIVE_INFINITY, west = Double.POSITIVE_INFINITY;
        double north = Double.NEGATIVE_INFINITY, east = Double.NEGATIVE_INFINITY;
        for (Node node : graph.nodes()) {
            south = Math.min(south, node.lat());
            north = Math.max(north, node.lat());
            west = Math.min(west, node.lon());
            east = Math.max(east, node.lon());
        }
        return new MapArea(south, west, north, east);
    }

    public boolean contains(double lat, double lon) {
        return lat >= south - MARGIN_DEG && lat <= north + MARGIN_DEG
                && lon >= west - MARGIN_DEG && lon <= east + MARGIN_DEG;
    }
}
