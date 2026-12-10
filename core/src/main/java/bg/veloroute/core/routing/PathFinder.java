package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.profile.RoutingProfile;

import java.util.Optional;

/** Finds the cheapest route between two nodes under a routing profile. */
public interface PathFinder {

    /** The cheapest route, or empty if the profile allows no route between the two nodes. */
    Optional<Route> findPath(Graph graph, Node from, Node to, RoutingProfile profile);
}
