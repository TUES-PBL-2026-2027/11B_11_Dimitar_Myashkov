package bg.veloroute.importer.osm;

/** Which way a bicycle may travel along an OSM way, relative to the order of its nodes. */
public enum Direction {
    BOTH,
    FORWARD,
    BACKWARD;

    public boolean allowsForward() {
        return this != BACKWARD;
    }

    public boolean allowsBackward() {
        return this != FORWARD;
    }
}
