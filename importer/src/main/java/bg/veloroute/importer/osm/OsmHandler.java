package bg.veloroute.importer.osm;

import java.util.List;
import java.util.Map;

/**
 * Receives OSM elements while a file is read. Elements arrive in file order: for the sorted
 * extracts from Geofabrik that is all nodes, then all ways, then all relations.
 */
public interface OsmHandler {

    /** @param tags the node's tags; an empty map for the many nodes without tags */
    default void node(long id, double lat, double lon, Map<String, String> tags) {
    }

    /** @param nodeIds the way's node ids in order; a closed way repeats its first id at the end */
    default void way(long id, long[] nodeIds, Map<String, String> tags) {
    }

    default void relation(long id, List<RelationMember> members, Map<String, String> tags) {
    }
}
