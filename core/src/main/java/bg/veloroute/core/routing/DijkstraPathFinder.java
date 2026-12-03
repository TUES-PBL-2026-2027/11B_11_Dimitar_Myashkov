package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Node;
import bg.veloroute.core.profile.RoutingProfile;

/** Dijkstra's algorithm: A* without a heuristic. Slower; used in tests as a reference for {@link AStarPathFinder}. */
public final class DijkstraPathFinder extends BestFirstPathFinder {

    @Override
    protected double heuristic(Node node, Node goal, RoutingProfile profile) {
        return 0;
    }
}
