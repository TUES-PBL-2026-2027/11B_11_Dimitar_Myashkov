package bg.veloroute.core.graph;

/**
 * Kind of way an edge belongs to, simplified from the OSM {@code highway=*} tag.
 *
 * <p>The ordinal is stored in {@code graph.bin}: add new values only at the end, and bump
 * {@link GraphFile}'s version if you reorder or remove any.
 */
public enum WayType {
    /** {@code highway=cycleway}. */
    CYCLEWAY,
    /** {@code highway=path, bridleway}. */
    PATH,
    /** {@code highway=footway, pedestrian}, sidewalks. */
    FOOTWAY,
    /** {@code highway=track}: field and forest roads. */
    TRACK,
    /** Quiet streets: {@code residential, living_street, service, unclassified}. */
    RESIDENTIAL,
    /** Big roads: {@code primary, secondary, tertiary} and their links. */
    MAJOR_ROAD,
    /** {@code highway=motorway, trunk} and their links. Never traversable. */
    MOTORWAY,
    /** {@code highway=steps}. Never traversable. */
    STEPS,
    /** Anything else that the importer keeps. */
    OTHER
}
