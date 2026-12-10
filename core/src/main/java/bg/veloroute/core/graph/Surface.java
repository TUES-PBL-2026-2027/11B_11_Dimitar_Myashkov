package bg.veloroute.core.graph;

/**
 * Road surface, simplified from the OSM {@code surface=*} tag.
 *
 * <p>The ordinal is stored in {@code graph.bin}: add new values only at the end.
 */
public enum Surface {
    /** Asphalt, concrete, smooth paving stones. */
    PAVED,
    /** Cobblestones: {@code sett, cobblestone, unhewn_cobblestone}. */
    SETT,
    /** {@code gravel, fine_gravel, compacted, pebblestone}. */
    GRAVEL,
    /** {@code dirt, ground, earth, grass, mud}. */
    DIRT,
    /** {@code sand}. */
    SAND,
    /** No surface tag. */
    UNKNOWN;

    /** Whether the surface counts as uneven (not asphalt) for the difficulty score. */
    public boolean isUneven() {
        return this == SETT || this == GRAVEL || this == DIRT || this == SAND;
    }
}
