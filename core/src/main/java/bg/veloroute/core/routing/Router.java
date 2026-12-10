package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.profile.RoutingProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Routes between two map points: snaps each point to a node, then runs the path finder.
 *
 * <p>Snapping is profile-aware: a point is snapped to the closest node that has at least one edge
 * the profile may use. Otherwise a click next to a sidewalk could snap to a node that strict mode
 * (no pushing) can never leave, and no route would be found even though one exists.
 *
 * <p>Points are also snapped only to the profile's main network (the largest {@link RideableAreas
 * area}), never to a small island such as a footway in a fenced campus that leads only to a road
 * closed to bicycles. The areas are computed once per profile, on first use, and cached.
 */
public final class Router {

    private final Graph graph;
    private final PathFinder pathFinder;
    private final Map<String, RideableAreas> areasByProfile = new ConcurrentHashMap<>();

    public Router(Graph graph) {
        this(graph, new AStarPathFinder());
    }

    public Router(Graph graph, PathFinder pathFinder) {
        this.graph = Objects.requireNonNull(graph, "graph");
        this.pathFinder = Objects.requireNonNull(pathFinder, "pathFinder");
    }

    /** The closest node in the profile's main network that it can ride from, or empty if there is none. */
    public Optional<Node> snap(double lat, double lon, RoutingProfile profile) {
        RideableAreas areas = areas(profile);
        return graph.nearestNode(lat, lon, node -> areas.inLargest(node)
                && graph.neighbours(node).stream().anyMatch(profile::isTraversable));
    }

    /** The rideable areas of a profile, ignoring obstacles; computed once and cached. */
    public RideableAreas areas(RoutingProfile profile) {
        RoutingProfile base = profile.withoutObstacles();
        return areasByProfile.computeIfAbsent(base.toString(), key -> RideableAreas.of(graph, base));
    }

    /** The cheapest route between two points, or empty if the profile allows none. */
    public Optional<Route> route(double fromLat, double fromLon, double toLat, double toLon, RoutingProfile profile) {
        Optional<Node> from = snap(fromLat, fromLon, profile);
        Optional<Node> to = snap(toLat, toLon, profile);
        if (from.isEmpty() || to.isEmpty()) {
            return Optional.empty();
        }
        return pathFinder.findPath(graph, from.get(), to.get(), profile);
    }

    /**
     * The route through the given points in this order, each {@code {lat, lon}}: the cheapest route of
     * every leg, joined. Empty if a point cannot be snapped or a leg has no route. Unlike trips, legs may
     * share streets (used for preset routes, which people draw).
     *
     * <p>Each point is snapped once, so consecutive legs meet at the same node. The pushing limit is
     * enforced per leg; check {@link Route#longestStretchM} if it must hold across the points too.
     */
    public Optional<Route> routeVia(List<double[]> points, RoutingProfile profile) {
        if (points.size() < 2) {
            throw new IllegalArgumentException("At least two points are needed, got " + points.size());
        }
        List<Node> nodes = new ArrayList<>(points.size());
        for (double[] point : points) {
            Optional<Node> node = snap(point[0], point[1], profile);
            if (node.isEmpty()) {
                return Optional.empty();
            }
            nodes.add(node.get());
        }
        List<Edge> edges = new ArrayList<>();
        for (int i = 0; i + 1 < nodes.size(); i++) {
            Optional<Route> leg = pathFinder.findPath(graph, nodes.get(i), nodes.get(i + 1), profile);
            if (leg.isEmpty()) {
                return Optional.empty();
            }
            edges.addAll(leg.get().edges());
        }
        return Optional.of(new Route(nodes.getFirst(), edges));
    }
}
