package bg.veloroute.importer;

import bg.veloroute.core.geo.Geo;
import bg.veloroute.importer.osm.OsmHandler;
import bg.veloroute.importer.osm.OsmSource;
import bg.veloroute.importer.osm.RelationMember;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A tiny hand-made OSM map for tests. Nodes are placed in metres north and east of central Sofia. */
final class TestOsm implements OsmSource {

    static final double ORIGIN_LAT = 42.6977;
    static final double ORIGIN_LON = 23.3219;

    private record N(long id, double lat, double lon, Map<String, String> tags) {
    }

    private record W(long id, long[] nodeIds, Map<String, String> tags) {
    }

    private record R(long id, List<RelationMember> members, Map<String, String> tags) {
    }

    private final List<N> nodes = new ArrayList<>();
    private final List<W> ways = new ArrayList<>();
    private final List<R> relations = new ArrayList<>();
    private final List<N> nodesAfterWays = new ArrayList<>();

    static double lat(double northM) {
        return ORIGIN_LAT + northM / Geo.METRES_PER_DEGREE;
    }

    static double lon(double eastM) {
        return ORIGIN_LON + eastM / (Geo.METRES_PER_DEGREE * Math.cos(Math.toRadians(ORIGIN_LAT)));
    }

    /** Metres north of the origin, the inverse of {@link #lat(double)}. */
    static double northM(double lat) {
        return (lat - ORIGIN_LAT) * Geo.METRES_PER_DEGREE;
    }

    static Map<String, String> tags(String text) {
        Map<String, String> tags = new HashMap<>();
        if (text != null && !text.isBlank()) {
            for (String pair : text.split(";")) {
                String[] kv = pair.split("=", 2);
                tags.put(kv[0].trim(), kv[1].trim());
            }
        }
        return tags;
    }

    TestOsm node(long id, double northM, double eastM) {
        return node(id, northM, eastM, "");
    }

    TestOsm node(long id, double northM, double eastM, String tagText) {
        nodes.add(new N(id, lat(northM), lon(eastM), tags(tagText)));
        return this;
    }

    TestOsm way(long id, String tagText, long... nodeIds) {
        ways.add(new W(id, nodeIds, tags(tagText)));
        return this;
    }

    TestOsm relation(long id, String tagText, RelationMember... members) {
        relations.add(new R(id, List.of(members), tags(tagText)));
        return this;
    }

    /** A node that arrives after the ways, as in an unsorted file. */
    TestOsm lateNode(long id, double northM, double eastM) {
        nodesAfterWays.add(new N(id, lat(northM), lon(eastM), Map.of()));
        return this;
    }

    static RelationMember outer(long wayId) {
        return new RelationMember(RelationMember.Type.WAY, wayId, "outer");
    }

    @Override
    public void read(OsmHandler handler) {
        nodes.forEach(n -> handler.node(n.id(), n.lat(), n.lon(), n.tags()));
        ways.forEach(w -> handler.way(w.id(), w.nodeIds(), w.tags()));
        nodesAfterWays.forEach(n -> handler.node(n.id(), n.lat(), n.lon(), n.tags()));
        relations.forEach(r -> handler.relation(r.id(), r.members(), r.tags()));
    }
}
