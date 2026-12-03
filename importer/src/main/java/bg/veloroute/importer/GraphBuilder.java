package bg.veloroute.importer;

import bg.veloroute.core.geo.Geo;
import bg.veloroute.core.graph.Barrier;
import bg.veloroute.core.graph.BikeAccess;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.Surface;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.importer.dem.ElevationModel;
import bg.veloroute.importer.dem.GeoTiffReader;
import bg.veloroute.importer.osm.Direction;
import bg.veloroute.importer.osm.NodeStore;
import bg.veloroute.importer.osm.OsmHandler;
import bg.veloroute.importer.osm.OsmSource;
import bg.veloroute.importer.osm.PbfFile;
import bg.veloroute.importer.osm.RelationMember;
import bg.veloroute.importer.osm.TagMapper;
import bg.veloroute.importer.park.ParkAreas;
import bg.veloroute.importer.park.Polygon;
import bg.veloroute.importer.park.RingAssembler;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Builds the road graph from OpenStreetMap data and an elevation model.
 *
 * <ol>
 *   <li>Pass 1 reads relations: which ways make up multipolygon parks.</li>
 *   <li>Pass 2 reads nodes and ways: coordinates in the area, barriers, routable ways, park outlines.</li>
 *   <li>Every pair of consecutive nodes of a routable way becomes an edge, in each allowed direction,
 *       with elevation, grade, park and barrier information.</li>
 *   <li>Small fragments disconnected from the network are dropped, so a click never snaps to them.</li>
 * </ol>
 */
public final class GraphBuilder {

    /**
     * Grades are measured over this length of way, to even out DEM noise. On the Sofia test trips
     * with FABDEM, 60, 100 and 150 m gave climbs within a few metres of each other; 100 m keeps short
     * real ramps (overpasses, underpasses) visible better than 150 m.
     */
    public static final double GRADE_WINDOW_M = 100;
    /** Each node's elevation is the average of the DEM at the node and four points this far away. */
    public static final double SMOOTHING_RADIUS_M = 15;
    /** Fragments with fewer nodes than this are dropped. */
    public static final int DEFAULT_MIN_FRAGMENT_NODES = 50;
    /** Parks are read from a slightly bigger area, so parks on the border are complete. */
    private static final double PARK_MARGIN_DEGREES = 0.02;

    private final ElevationModel elevation;
    private final BoundingBox area;
    private final int minFragmentNodes;

    public GraphBuilder(ElevationModel elevation, BoundingBox area) {
        this(elevation, area, DEFAULT_MIN_FRAGMENT_NODES);
    }

    public GraphBuilder(ElevationModel elevation, BoundingBox area, int minFragmentNodes) {
        this.elevation = Objects.requireNonNull(elevation, "elevation");
        this.area = Objects.requireNonNull(area, "area");
        this.minFragmentNodes = minFragmentNodes;
    }

    /** Builds the graph for an area from an {@code .osm.pbf} file and one 1° DEM tile (FABDEM or Copernicus GLO-30). */
    public static ImportResult fromOsm(Path pbf, Path demTile, BoundingBox area) throws IOException {
        return new GraphBuilder(GeoTiffReader.read(demTile), area).build(new PbfFile(pbf));
    }

    public ImportResult build(OsmSource osm) throws IOException {
        long start = System.nanoTime();

        Map<Long, List<Long>> parkRelations = findParkRelations(osm);
        Set<Long> parkMemberWays = new HashSet<>();
        parkRelations.values().forEach(parkMemberWays::addAll);

        Collector data = new Collector(area.expandedBy(PARK_MARGIN_DEGREES), parkMemberWays);
        osm.read(data);

        ParkAreas parks = buildParks(data, parkRelations);
        List<Run> runs = cutToArea(data);
        Map<Long, Node> nodes = createNodes(runs, data.coordinates);
        levelBridgesAndTunnels(runs, nodes);
        List<Edge> edges = createEdges(runs, nodes, parks, data.barriers);

        Graph.Builder graph = Graph.builder();
        int dropped = addConnectedEdges(edges, graph);
        Graph built = graph.build();

        long durationMs = (System.nanoTime() - start) / 1_000_000;
        return new ImportResult(built, new ImportResult.Stats(
                runs.size(), parks.size(), built.nodeCount(), built.edgeCount(), dropped, durationMs));
    }

    // --- Pass 1: relations ------------------------------------------------------------------

    private static Map<Long, List<Long>> findParkRelations(OsmSource osm) throws IOException {
        Map<Long, List<Long>> outerWays = new HashMap<>();
        osm.read(new OsmHandler() {
            @Override
            public void relation(long id, List<RelationMember> members, Map<String, String> tags) {
                if ("multipolygon".equals(tags.get("type")) && TagMapper.isPark(tags)) {
                    List<Long> ways = new ArrayList<>();
                    for (RelationMember member : members) {
                        boolean outer = member.role().isEmpty() || "outer".equals(member.role());
                        if (member.type() == RelationMember.Type.WAY && outer) {
                            ways.add(member.id());
                        }
                    }
                    outerWays.put(id, ways);
                }
            }
        });
        return outerWays;
    }

    // --- Pass 2: nodes and ways ---------------------------------------------------------------

    /** A routable OSM way with its tags already translated. */
    private record RoutableWay(long[] nodeIds, WayType type, Surface surface, BikeAccess access,
                               boolean bikeLane, Direction direction, boolean bridgeOrTunnel) {
    }

    /** A stretch of a routable way that lies inside the area. */
    private record Run(RoutableWay way, long[] nodeIds) {
    }

    private static final class Collector implements OsmHandler {
        private final BoundingBox storedArea;
        private final Set<Long> parkMemberWays;
        final NodeStore coordinates = new NodeStore(1 << 20);
        final Map<Long, Barrier> barriers = new HashMap<>();
        final List<RoutableWay> ways = new ArrayList<>();
        final List<long[]> closedParkWays = new ArrayList<>();
        final Map<Long, long[]> parkMemberNodes = new HashMap<>();
        private boolean waysStarted;

        Collector(BoundingBox storedArea, Set<Long> parkMemberWays) {
            this.storedArea = storedArea;
            this.parkMemberWays = parkMemberWays;
        }

        @Override
        public void node(long id, double lat, double lon, Map<String, String> tags) {
            if (waysStarted) {
                throw new IllegalStateException("The OSM file must be sorted (all nodes before ways); node " + id
                        + " came after a way. Sort it with: osmium sort in.osm.pbf -o sorted.osm.pbf");
            }
            if (!storedArea.contains(lat, lon)) {
                return;
            }
            coordinates.put(id, lat, lon);
            if (!tags.isEmpty()) {
                Barrier barrier = TagMapper.barrier(tags);
                if (barrier != Barrier.NONE) {
                    barriers.put(id, barrier);
                }
            }
        }

        @Override
        public void way(long id, long[] nodeIds, Map<String, String> tags) {
            waysStarted = true;
            Optional<WayType> type = TagMapper.wayType(tags);
            if (type.isPresent() && anyStored(nodeIds)) {
                ways.add(new RoutableWay(nodeIds, type.get(), TagMapper.surface(tags), TagMapper.bikeAccess(tags),
                        TagMapper.hasBikeLane(tags), TagMapper.direction(tags), TagMapper.isBridgeOrTunnel(tags)));
            }
            boolean closed = nodeIds.length >= 4 && nodeIds[0] == nodeIds[nodeIds.length - 1];
            if (TagMapper.isPark(tags) && closed) {
                closedParkWays.add(nodeIds);
            }
            if (parkMemberWays.contains(id)) {
                parkMemberNodes.put(id, nodeIds);
            }
        }

        private boolean anyStored(long[] nodeIds) {
            for (long id : nodeIds) {
                if (coordinates.contains(id)) {
                    return true;
                }
            }
            return false;
        }
    }

    // --- Parks --------------------------------------------------------------------------------

    private static ParkAreas buildParks(Collector data, Map<Long, List<Long>> parkRelations) {
        List<long[]> rings = new ArrayList<>(data.closedParkWays);
        for (List<Long> wayIds : parkRelations.values()) {
            List<long[]> pieces = new ArrayList<>();
            for (long wayId : wayIds) {
                long[] nodeIds = data.parkMemberNodes.get(wayId);
                if (nodeIds != null) {
                    pieces.add(nodeIds);
                }
            }
            rings.addAll(RingAssembler.assemble(pieces));
        }

        List<Polygon> polygons = new ArrayList<>();
        for (long[] ring : rings) {
            double[] lats = new double[ring.length];
            double[] lons = new double[ring.length];
            boolean complete = true;
            for (int i = 0; i < ring.length && complete; i++) {
                lats[i] = data.coordinates.lat(ring[i]);
                lons[i] = data.coordinates.lon(ring[i]);
                complete = !Double.isNaN(lats[i]);
            }
            if (complete) {
                polygons.add(new Polygon(lats, lons));
            }
        }
        return new ParkAreas(polygons);
    }

    // --- Graph --------------------------------------------------------------------------------

    /** Splits each routable way into the stretches whose nodes lie inside the area. */
    private List<Run> cutToArea(Collector data) {
        List<Run> runs = new ArrayList<>();
        for (RoutableWay way : data.ways) {
            List<Long> current = new ArrayList<>();
            for (long id : way.nodeIds()) {
                double lat = data.coordinates.lat(id);
                double lon = data.coordinates.lon(id);
                if (!Double.isNaN(lat) && area.contains(lat, lon)) {
                    current.add(id);
                } else {
                    addRun(runs, way, current);
                    current.clear();
                }
            }
            addRun(runs, way, current);
        }
        return runs;
    }

    private static void addRun(List<Run> runs, RoutableWay way, List<Long> nodeIds) {
        if (nodeIds.size() >= 2) {
            runs.add(new Run(way, nodeIds.stream().mapToLong(Long::longValue).toArray()));
        }
    }

    private Map<Long, Node> createNodes(List<Run> runs, NodeStore coordinates) {
        Map<Long, Node> nodes = new HashMap<>();
        for (Run run : runs) {
            for (long id : run.nodeIds()) {
                nodes.computeIfAbsent(id, key -> {
                    double lat = coordinates.lat(key);
                    double lon = coordinates.lon(key);
                    return new Node(key, lat, lon, smoothedElevation(lat, lon));
                });
            }
        }
        return nodes;
    }

    private double smoothedElevation(double lat, double lon) {
        double dLat = SMOOTHING_RADIUS_M / Geo.METRES_PER_DEGREE;
        double dLon = dLat / Math.cos(Math.toRadians(lat));
        double[] samples = {
                elevation.elevationAt(lat, lon),
                elevation.elevationAt(lat + dLat, lon),
                elevation.elevationAt(lat - dLat, lon),
                elevation.elevationAt(lat, lon + dLon),
                elevation.elevationAt(lat, lon - dLon),
        };
        double sum = 0;
        int count = 0;
        for (double sample : samples) {
            if (!Double.isNaN(sample)) {
                sum += sample;
                count++;
            }
        }
        return count > 0 ? sum / count : Double.NaN;
    }

    /**
     * On bridges and in tunnels the DEM shows the valley or the hill, not the road. Their inner
     * nodes get elevations interpolated between the two ends, so the grade is constant.
     */
    private static void levelBridgesAndTunnels(List<Run> runs, Map<Long, Node> nodes) {
        for (Run run : runs) {
            long[] ids = run.nodeIds();
            if (!run.way().bridgeOrTunnel() || ids.length < 3) {
                continue;
            }
            double[] distance = cumulativeDistance(ids, nodes);
            double total = distance[ids.length - 1];
            double startElevation = nodes.get(ids[0]).elevation();
            double endElevation = nodes.get(ids[ids.length - 1]).elevation();
            if (total == 0 || Double.isNaN(startElevation) || Double.isNaN(endElevation)) {
                continue;
            }
            for (int i = 1; i < ids.length - 1; i++) {
                Node old = nodes.get(ids[i]);
                double level = startElevation + (endElevation - startElevation) * distance[i] / total;
                nodes.put(ids[i], new Node(old.id(), old.lat(), old.lon(), level));
            }
        }
    }

    private static List<Edge> createEdges(List<Run> runs, Map<Long, Node> nodes, ParkAreas parks,
                                          Map<Long, Barrier> barriers) {
        List<Edge> edges = new ArrayList<>();
        for (Run run : runs) {
            RoutableWay way = run.way();
            long[] ids = run.nodeIds();
            double[] distance = cumulativeDistance(ids, nodes);
            double[] elevations = new double[ids.length];
            for (int i = 0; i < ids.length; i++) {
                elevations[i] = nodes.get(ids[i]).elevation();
            }
            double[] grades = GradeCalculator.segmentGrades(distance, elevations, GRADE_WINDOW_M);

            for (int i = 0; i < ids.length - 1; i++) {
                Node a = nodes.get(ids[i]);
                Node b = nodes.get(ids[i + 1]);
                if (a.id() == b.id()) {
                    continue;
                }
                double length = distance[i + 1] - distance[i];
                boolean inPark = parks.contains((a.lat() + b.lat()) / 2, (a.lon() + b.lon()) / 2);
                // A barrier is paid when entering its node, so passing through it costs it once.
                if (way.direction().allowsForward()) {
                    edges.add(new Edge(a, b, length, way.type(), way.surface(), way.access(), way.bikeLane(),
                            inPark, barriers.getOrDefault(b.id(), Barrier.NONE), grades[i]));
                }
                if (way.direction().allowsBackward()) {
                    edges.add(new Edge(b, a, length, way.type(), way.surface(), way.access(), way.bikeLane(),
                            inPark, barriers.getOrDefault(a.id(), Barrier.NONE), -grades[i]));
                }
            }
        }
        return edges;
    }

    private static double[] cumulativeDistance(long[] ids, Map<Long, Node> nodes) {
        double[] distance = new double[ids.length];
        for (int i = 1; i < ids.length; i++) {
            distance[i] = distance[i - 1] + nodes.get(ids[i - 1]).distanceM(nodes.get(ids[i]));
        }
        return distance;
    }

    /**
     * Adds the edges of every fragment with at least {@link #minFragmentNodes} nodes, treating
     * edges as undirected. Returns the number of nodes dropped.
     */
    private int addConnectedEdges(List<Edge> edges, Graph.Builder graph) {
        Map<Long, Integer> index = new HashMap<>();
        for (Edge edge : edges) {
            index.putIfAbsent(edge.from().id(), index.size());
            index.putIfAbsent(edge.to().id(), index.size());
        }
        int[] parent = new int[index.size()];
        for (int i = 0; i < parent.length; i++) {
            parent[i] = i;
        }
        for (Edge edge : edges) {
            union(parent, index.get(edge.from().id()), index.get(edge.to().id()));
        }
        int[] fragmentSize = new int[parent.length];
        for (int i = 0; i < parent.length; i++) {
            fragmentSize[find(parent, i)]++;
        }

        for (Edge edge : edges) {
            if (fragmentSize[find(parent, index.get(edge.from().id()))] >= minFragmentNodes) {
                graph.addEdge(edge);
            }
        }
        int dropped = 0;
        for (int i = 0; i < parent.length; i++) {
            if (find(parent, i) == i && fragmentSize[i] < minFragmentNodes) {
                dropped += fragmentSize[i];
            }
        }
        return dropped;
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]]; // path halving
            i = parent[i];
        }
        return i;
    }

    private static void union(int[] parent, int a, int b) {
        int rootA = find(parent, a);
        int rootB = find(parent, b);
        if (rootA != rootB) {
            parent[rootA] = rootB;
        }
    }
}
