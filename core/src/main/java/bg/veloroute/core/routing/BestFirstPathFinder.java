package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.profile.RoutingProfile;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Best-first graph search shared by A* and Dijkstra; they differ only in {@link #heuristic}.
 * With a consistent heuristic, a node's cost is final the first time it leaves the queue.
 */
abstract class BestFirstPathFinder implements PathFinder {

    /** Estimated remaining cost from {@code node} to {@code goal}. Must never overestimate. */
    protected abstract double heuristic(Node node, Node goal, RoutingProfile profile);

    @Override
    public final Optional<Route> findPath(Graph graph, Node from, Node to, RoutingProfile profile) {
        Objects.requireNonNull(graph, "graph");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(profile, "profile");

        Map<Long, Double> bestCost = new HashMap<>();
        Map<Long, Edge> arrivedVia = new HashMap<>();
        Set<Long> settled = new HashSet<>();
        PriorityQueue<QueueEntry> open = new PriorityQueue<>(Comparator.comparingDouble(QueueEntry::estimate));

        bestCost.put(from.id(), 0.0);
        open.add(new QueueEntry(from, 0.0, heuristic(from, to, profile)));

        while (!open.isEmpty()) {
            QueueEntry current = open.poll();
            Node node = current.node();
            if (!settled.add(node.id())) {
                continue; // a cheaper entry for this node was already processed
            }
            if (node.id() == to.id()) {
                return Optional.of(rebuild(from, to, arrivedVia));
            }
            for (Edge edge : graph.neighbours(node)) {
                Node next = edge.to();
                if (settled.contains(next.id()) || !profile.isTraversable(edge)) {
                    continue;
                }
                double cost = current.cost() + profile.edgeCost(edge);
                if (cost < bestCost.getOrDefault(next.id(), Double.POSITIVE_INFINITY)) {
                    bestCost.put(next.id(), cost);
                    arrivedVia.put(next.id(), edge);
                    open.add(new QueueEntry(next, cost, cost + heuristic(next, to, profile)));
                }
            }
        }
        return Optional.empty();
    }

    private static Route rebuild(Node from, Node to, Map<Long, Edge> arrivedVia) {
        Deque<Edge> edges = new ArrayDeque<>();
        long current = to.id();
        while (current != from.id()) {
            Edge edge = arrivedVia.get(current);
            edges.addFirst(edge);
            current = edge.from().id();
        }
        return new Route(from, new ArrayList<>(edges));
    }

    private record QueueEntry(Node node, double cost, double estimate) {
    }
}
