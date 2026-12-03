package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.profile.RoutingProfile;

import java.util.Objects;
import java.util.Optional;

/**
 * Routes between two map points: snaps each point to a node, then runs the path finder.
 *
 * <p>Snapping is profile-aware: a point is snapped to the closest node that has at least one edge
 * the profile may use. Otherwise a click next to a sidewalk could snap to a node that strict mode
 * (no pushing) can never leave, and no route would be found even though one exists.
 */
public final class Router {

    private final Graph graph;
    private final PathFinder pathFinder;

    public Router(Graph graph) {
        this(graph, new AStarPathFinder());
    }

    public Router(Graph graph, PathFinder pathFinder) {
        this.graph = Objects.requireNonNull(graph, "graph");
        this.pathFinder = Objects.requireNonNull(pathFinder, "pathFinder");
    }

    /** The closest node from which the profile can ride somewhere, or empty if there is none. */
    public Optional<Node> snap(double lat, double lon, RoutingProfile profile) {
        return graph.nearestNode(lat, lon,
                node -> graph.neighbours(node).stream().anyMatch(profile::isTraversable));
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
}
