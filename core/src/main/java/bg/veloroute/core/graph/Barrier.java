package bg.veloroute.core.graph;

/**
 * A barrier on an edge, from OSM {@code barrier=*} on the edge's nodes.
 *
 * <p>The ordinal is stored in {@code graph.bin}: add new values only at the end.
 */
public enum Barrier {
    NONE,
    /** {@code barrier=kerb} that is raised (not {@code kerb=lowered / flush}). */
    KERB,
    /** {@code barrier=cycle_barrier}. */
    CYCLE_BARRIER
}
