package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Node;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;

/** A found route: a chain of connected edges, with statistics and export to GeoJSON and GPX. */
public final class Route {

    private final Node start;
    private final List<Edge> edges;

    /**
     * @param start first node; needed because a route from a node to itself has no edges
     * @param edges edges in travel order; each must start where the previous one ended
     */
    public Route(Node start, List<Edge> edges) {
        this.start = Objects.requireNonNull(start, "start");
        this.edges = List.copyOf(edges);
        Node current = start;
        for (Edge edge : this.edges) {
            if (edge.from().id() != current.id()) {
                throw new IllegalArgumentException("Edges are not connected at node " + current.id());
            }
            current = edge.to();
        }
    }

    public Node start() {
        return start;
    }

    public Node end() {
        return edges.isEmpty() ? start : edges.getLast().to();
    }

    public List<Edge> edges() {
        return edges;
    }

    /** Every node along the route, start and end included. */
    public List<Node> nodes() {
        List<Node> nodes = new ArrayList<>(edges.size() + 1);
        nodes.add(start);
        for (Edge edge : edges) {
            nodes.add(edge.to());
        }
        return nodes;
    }

    public double distanceM() {
        return edges.stream().mapToDouble(Edge::lengthM).sum();
    }

    /**
     * Rises and dips smaller than this are treated as noise in the elevation data: they are not
     * counted as climb or descent. Without it, 1 m of jitter every few metres adds up to tens of
     * metres of "climb" on a flat ride.
     */
    public static final double CLIMB_THRESHOLD_M = 3.0;

    /** Total climb in metres, from the edges' (smoothed) grades, ignoring bumps under {@link #CLIMB_THRESHOLD_M}. */
    public double ascentM() {
        return climbAndDescent()[0];
    }

    /** Total descent in metres, as a positive number; see {@link #ascentM()}. */
    public double descentM() {
        return climbAndDescent()[1];
    }

    /**
     * Follows the height along the route and counts a change only once it moves at least the
     * threshold away from the last counted point. What is left at the end is counted too, so
     * climb minus descent is always the net change in height.
     */
    private double[] climbAndDescent() {
        double height = 0;
        double reference = 0;
        double ascent = 0;
        double descent = 0;
        for (Edge edge : edges) {
            height += edge.grade() * edge.lengthM() / 100.0;
            if (height - reference >= CLIMB_THRESHOLD_M) {
                ascent += height - reference;
                reference = height;
            } else if (reference - height >= CLIMB_THRESHOLD_M) {
                descent += reference - height;
                reference = height;
            }
        }
        if (height > reference) {
            ascent += height - reference;
        } else {
            descent += reference - height;
        }
        return new double[]{ascent, descent};
    }

    /** Steepest climb in percent; 0 for a route that never climbs. */
    public double maxGrade() {
        return Math.max(0, edges.stream().mapToDouble(Edge::grade).max().orElse(0));
    }

    public double bikeInfraShare() {
        return shareOfLength(Edge::isBikeInfrastructure);
    }

    public double unevenShare() {
        return shareOfLength(e -> e.surface().isUneven());
    }

    /** Length of the longest run of consecutive edges that all match, e.g. the longest pushing stretch. */
    public double longestStretchM(Predicate<Edge> condition) {
        double longest = 0;
        double current = 0;
        for (Edge edge : edges) {
            current = condition.test(edge) ? current + edge.lengthM() : 0;
            longest = Math.max(longest, current);
        }
        return longest;
    }

    public RouteStats stats() {
        return new RouteStats(distanceM(), ascentM(), descentM(), maxGrade(), unevenShare(), bikeInfraShare());
    }

    /** Distance and elevation at every node that has elevation data, for the elevation chart. */
    public List<ElevationPoint> elevationProfile() {
        List<ElevationPoint> points = new ArrayList<>();
        double distance = 0;
        if (start.hasElevation()) {
            points.add(new ElevationPoint(0, start.elevation()));
        }
        for (Edge edge : edges) {
            distance += edge.lengthM();
            if (edge.to().hasElevation()) {
                points.add(new ElevationPoint(distance, edge.to().elevation()));
            }
        }
        return points;
    }

    /** The route as a GeoJSON Feature with a LineString geometry and the statistics as properties. */
    public String toGeoJson() {
        List<Node> nodes = nodes();
        if (nodes.size() == 1) {
            nodes.add(start); // a LineString needs at least two positions
        }
        StringBuilder json = new StringBuilder(64 + nodes.size() * 40);
        json.append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[");
        for (int i = 0; i < nodes.size(); i++) {
            Node node = nodes.get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append(format("[%.6f,%.6f", node.lon(), node.lat()));
            if (node.hasElevation()) {
                json.append(format(",%.1f", node.elevation()));
            }
            json.append(']');
        }
        RouteStats s = stats();
        json.append("]},\"properties\":{")
                .append(format("\"distanceM\":%.1f,", s.distanceM()))
                .append(format("\"ascentM\":%.1f,", s.ascentM()))
                .append(format("\"descentM\":%.1f,", s.descentM()))
                .append(format("\"maxGrade\":%.1f,", s.maxGrade()))
                .append(format("\"unevenShare\":%.3f,", s.unevenShare()))
                .append(format("\"bikeInfraShare\":%.3f", s.bikeInfraShare()))
                .append("}}");
        return json.toString();
    }

    /** The route as a GPX 1.1 track, for GPS devices, Strava, Komoot, etc. */
    public String toGpx(String name) {
        StringBuilder gpx = new StringBuilder(256 + edges.size() * 80);
        gpx.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                .append("<gpx version=\"1.1\" creator=\"VeloRoute\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
                .append("  <trk>\n")
                .append("    <name>").append(escapeXml(name)).append("</name>\n")
                .append("    <trkseg>\n");
        for (Node node : nodes()) {
            gpx.append(format("      <trkpt lat=\"%.6f\" lon=\"%.6f\">", node.lat(), node.lon()));
            if (node.hasElevation()) {
                gpx.append(format("<ele>%.1f</ele>", node.elevation()));
            }
            gpx.append("</trkpt>\n");
        }
        gpx.append("    </trkseg>\n  </trk>\n</gpx>\n");
        return gpx.toString();
    }

    private double shareOfLength(Predicate<Edge> predicate) {
        double total = distanceM();
        if (total == 0) {
            return 0;
        }
        double matching = edges.stream().filter(predicate).mapToDouble(Edge::lengthM).sum();
        return matching / total;
    }

    private static String format(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    private static String escapeXml(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
