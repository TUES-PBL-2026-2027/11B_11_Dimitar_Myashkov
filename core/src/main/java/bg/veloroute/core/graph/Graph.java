package bg.veloroute.core.graph;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The road network: nodes and the directed edges leaving each node. Immutable once built.
 *
 * <p>How adjacency is stored is an implementation detail; callers use {@link #neighbours(Node)} and
 * {@link #nearestNode(double, double)}, so the representation can later move to primitive arrays.
 */
public final class Graph {

    private final Map<Long, Node> nodes;
    private final Map<Long, List<Edge>> adjacency;
    private final int edgeCount;
    private final SpatialGrid grid;

    private Graph(Map<Long, Node> nodes, Map<Long, List<Edge>> adjacency) {
        this.nodes = Collections.unmodifiableMap(nodes);
        Map<Long, List<Edge>> frozen = new LinkedHashMap<>();
        int count = 0;
        for (Map.Entry<Long, List<Edge>> entry : adjacency.entrySet()) {
            frozen.put(entry.getKey(), List.copyOf(entry.getValue()));
            count += entry.getValue().size();
        }
        this.adjacency = Collections.unmodifiableMap(frozen);
        this.edgeCount = count;
        // Only nodes with outgoing edges are useful start or end points of a route.
        this.grid = new SpatialGrid(this.adjacency.keySet().stream().map(nodes::get).toList());
    }

    public static Builder builder() {
        return new Builder();
    }

    public int nodeCount() {
        return nodes.size();
    }

    public int edgeCount() {
        return edgeCount;
    }

    public Optional<Node> node(long id) {
        return Optional.ofNullable(nodes.get(id));
    }

    /** All nodes, including those without edges. */
    public Collection<Node> nodes() {
        return nodes.values();
    }

    /** All directed edges. */
    public Stream<Edge> edges() {
        return adjacency.values().stream().flatMap(List::stream);
    }

    /** Edges leaving the given node. */
    public List<Edge> neighbours(Node node) {
        return adjacency.getOrDefault(node.id(), List.of());
    }

    /** The node with outgoing edges closest to the given point, or empty if the graph has no edges. */
    public Optional<Node> nearestNode(double lat, double lon) {
        return grid.nearest(lat, lon, node -> true);
    }

    /** The closest node with outgoing edges that also passes {@code accept}, or empty if there is none. */
    public Optional<Node> nearestNode(double lat, double lon, Predicate<Node> accept) {
        return grid.nearest(lat, lon, accept);
    }

    /** Collects nodes and edges, then freezes them into a {@link Graph}. */
    public static final class Builder {
        private final Map<Long, Node> nodes = new LinkedHashMap<>();
        private final Map<Long, List<Edge>> adjacency = new LinkedHashMap<>();

        private Builder() {
        }

        public Builder addNode(Node node) {
            Node existing = nodes.putIfAbsent(node.id(), node);
            if (existing != null && !existing.equals(node)) {
                throw new IllegalArgumentException("Two different nodes with id " + node.id());
            }
            return this;
        }

        /** Adds a directed edge; its end nodes are added if missing. */
        public Builder addEdge(Edge edge) {
            addNode(edge.from());
            addNode(edge.to());
            adjacency.computeIfAbsent(edge.from().id(), id -> new ArrayList<>()).add(edge);
            return this;
        }

        /** Adds the edge and its reverse. */
        public Builder addTwoWay(Edge edge) {
            return addEdge(edge).addEdge(edge.reversed());
        }

        public Graph build() {
            return new Graph(new LinkedHashMap<>(nodes), adjacency);
        }
    }
}
