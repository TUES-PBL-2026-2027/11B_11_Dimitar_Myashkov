package bg.veloroute.importer.osm;

/**
 * One member of an OSM relation.
 *
 * @param type what the member is
 * @param id   the member's OSM id
 * @param role e.g. {@code "outer"} or {@code "inner"} in a multipolygon; may be empty
 */
public record RelationMember(Type type, long id, String role) {

    public enum Type {
        NODE,
        WAY,
        RELATION
    }
}
