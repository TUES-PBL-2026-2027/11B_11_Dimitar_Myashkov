package bg.veloroute.importer;

import bg.veloroute.core.graph.Graph;

/**
 * What an import produced.
 *
 * @param graph the road graph
 * @param stats counts and timing, for the import report
 */
public record ImportResult(Graph graph, Stats stats) {

    /**
     * @param routableWays      OSM ways (or pieces of ways) inside the area that became edges
     * @param parks             park polygons found
     * @param nodes             graph nodes
     * @param edges             directed graph edges
     * @param droppedNodes      nodes removed because their fragment of the network was too small
     * @param durationMs        how long the import took
     */
    public record Stats(int routableWays, int parks, int nodes, int edges, int droppedNodes, long durationMs) {

        @Override
        public String toString() {
            return String.format("%,d ways, %,d parks → %,d nodes, %,d edges (%,d nodes in small fragments dropped) in %.1f s",
                    routableWays, parks, nodes, edges, droppedNodes, durationMs / 1000.0);
        }
    }
}
