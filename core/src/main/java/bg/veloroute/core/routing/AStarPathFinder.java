package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Node;
import bg.veloroute.core.profile.RoutingProfile;

/**
 * A* search. The heuristic is the straight-line (haversine) distance to the goal times the
 * profile's cheapest possible cost per metre. It never overestimates, so the route is optimal.
 */
public final class AStarPathFinder extends BestFirstPathFinder {

    @Override
    protected double heuristic(Node node, Node goal, RoutingProfile profile) {
        return node.distanceM(goal) * profile.minCostPerMetre();
    }
}
