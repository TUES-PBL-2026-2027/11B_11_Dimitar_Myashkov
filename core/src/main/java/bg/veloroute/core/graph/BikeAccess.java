package bg.veloroute.core.graph;

/**
 * Whether bicycles may use a way, from OSM {@code bicycle=*} and {@code access=*}.
 *
 * <p>The ordinal is stored in {@code graph.bin}: add new values only at the end.
 */
public enum BikeAccess {
    /** {@code bicycle=designated}: built for bikes. */
    DESIGNATED,
    /** {@code bicycle=yes / permissive}. */
    YES,
    /** No bicycle tag; access depends on the way type. */
    UNKNOWN,
    /** {@code bicycle=no}, {@code access=private / no}. Never traversable. */
    NO
}
