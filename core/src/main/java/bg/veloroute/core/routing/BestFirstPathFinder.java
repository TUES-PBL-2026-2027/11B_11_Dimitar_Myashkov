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
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;

/**
 * Best-first graph search shared by A* and Dijkstra; they differ only in {@link #heuristic}.
 * With a consistent heuristic, a state's cost is final the first time it leaves the queue.
 *
 * <p>A search state is a node plus a <em>push state</em>: how many metres the bike has been pushed
 * since it was last ridden (rounded up to whole metres, so the limit is never exceeded). That makes
 * the profile's {@link RoutingProfile#maxPushM() pushing limit} exact: the cheapest way to a node
 * may have used up the pushing allowance that a more expensive way still has.
 *
 * <p>The limit does not apply to getting out of a footway at the start, or into one at the end:
 * if the start has no way the bike can be ridden on, the first stretch of pushing is free
 * ({@link #START}); if the destination has none, the last stretch may go over the limit
 * ({@link #OVER}), but then nothing but pushing to the destination follows.
 *
 * <p>Push states are ordered: a lower one allows everything a higher one does. A state is skipped
 * when its node was already reached more cheaply with a lower or equal push state.
 */
abstract class BestFirstPathFinder implements PathFinder {

    /** The push state is kept in the low bits of a state key: node id × 2^PUSH_BITS + push state. */
    private static final int PUSH_BITS = 12;
    /** Pushing from a start that has no rideable way; not counted. */
    private static final int START = 0;
    /** Pushed 0 m since last riding. Pushed m metres is {@code RIDDEN + m}. */
    private static final int RIDDEN = 1;
    /** Over the limit on the last stretch: may only push on to the destination. */
    private static final int OVER = (1 << PUSH_BITS) - 1;

    /** Estimated remaining cost from {@code node} to {@code goal}. Must never overestimate. */
    protected abstract double heuristic(Node node, Node goal, RoutingProfile profile);

    @Override
    public final Optional<Route> findPath(Graph graph, Node from, Node to, RoutingProfile profile) {
        Objects.requireNonNull(graph, "graph");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(profile, "profile");
        double maxPushM = profile.maxPushM();
        boolean limited = maxPushM < OVER - RIDDEN;
        boolean freeStart = limited && !hasRideableWay(graph, from, profile);
        boolean freeEnd = limited && !hasRideableWay(graph, to, profile);

        Map<Long, Double> bestCost = new HashMap<>();
        Map<Long, Arrival> arrivals = new HashMap<>();
        Map<Long, Integer> leastPushSettled = new HashMap<>();
        PriorityQueue<QueueEntry> open = new PriorityQueue<>(Comparator.comparingDouble(QueueEntry::estimate));

        int startState = freeStart ? START : RIDDEN;
        long startKey = key(from, startState);
        bestCost.put(startKey, 0.0);
        open.add(new QueueEntry(from, startState, 0.0, heuristic(from, to, profile)));

        while (!open.isEmpty()) {
            QueueEntry current = open.poll();
            Node node = current.node();
            Integer settled = leastPushSettled.get(node.id());
            if (settled != null && settled <= current.push()) {
                continue; // reached before, more cheaply and with no less pushing allowance
            }
            leastPushSettled.put(node.id(), current.push());
            if (node.id() == to.id()) {
                return Optional.of(rebuild(from, startKey, key(node, current.push()), arrivals));
            }
            for (Edge edge : graph.neighbours(node)) {
                if (!profile.isTraversable(edge)) {
                    continue;
                }
                int push = limited ? nextPush(current.push(), edge, profile, maxPushM, freeEnd) : RIDDEN;
                if (push < 0) {
                    continue;
                }
                Node next = edge.to();
                Integer nextSettled = leastPushSettled.get(next.id());
                if (nextSettled != null && nextSettled <= push) {
                    continue;
                }
                long nextKey = key(next, push);
                double cost = current.cost() + profile.edgeCost(edge);
                if (cost < bestCost.getOrDefault(nextKey, Double.POSITIVE_INFINITY)) {
                    bestCost.put(nextKey, cost);
                    arrivals.put(nextKey, new Arrival(edge, key(node, current.push())));
                    open.add(new QueueEntry(next, push, cost, cost + heuristic(next, to, profile)));
                }
            }
        }
        return Optional.empty();
    }

    /** The push state after using an edge, or -1 if the edge may not be used in this state. */
    private static int nextPush(int push, Edge edge, RoutingProfile profile, double maxPushM, boolean freeEnd) {
        if (!profile.isPushing(edge)) {
            return push == OVER ? -1 : RIDDEN; // riding starts the count again
        }
        if (push == START || push == OVER) {
            return push;
        }
        int pushedM = push - RIDDEN + (int) Math.ceil(edge.lengthM());
        if (pushedM <= maxPushM) {
            return RIDDEN + pushedM;
        }
        return freeEnd ? OVER : -1;
    }

    /**
     * Whether the node is on a way the profile can ride (not just push) on. Asked of the plain
     * profile: per-request exclusions (obstacles, nodes a trip already used) do not turn a street
     * into a footway.
     */
    private static boolean hasRideableWay(Graph graph, Node node, RoutingProfile profile) {
        RoutingProfile plain = profile.withoutObstacles();
        return graph.neighbours(node).stream().anyMatch(e -> plain.isTraversable(e) && !plain.isPushing(e));
    }

    private static long key(Node node, int push) {
        return (node.id() << PUSH_BITS) | push;
    }

    private static Route rebuild(Node from, long startKey, long goalKey, Map<Long, Arrival> arrivals) {
        Deque<Edge> edges = new ArrayDeque<>();
        long current = goalKey;
        while (current != startKey) {
            Arrival arrival = arrivals.get(current);
            edges.addFirst(arrival.edge());
            current = arrival.previous();
        }
        return new Route(from, new ArrayList<>(edges));
    }

    /** How a state was reached: over which edge, from which state. */
    private record Arrival(Edge edge, long previous) {
    }

    private record QueueEntry(Node node, int push, double cost, double estimate) {
    }
}
