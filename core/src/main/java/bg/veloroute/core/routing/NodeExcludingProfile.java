package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.profile.RoutingProfile;

import java.util.Objects;
import java.util.Set;

/**
 * Wraps a profile and forbids entering a set of nodes (Decorator pattern). The trip planner uses
 * it so that a leg never touches a street or junction an earlier leg already used.
 */
final class NodeExcludingProfile implements RoutingProfile {

    private final RoutingProfile delegate;
    private final Set<Long> excluded;

    NodeExcludingProfile(RoutingProfile delegate, Set<Long> excluded) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.excluded = Objects.requireNonNull(excluded, "excluded");
    }

    @Override
    public String name() {
        return delegate.name();
    }

    @Override
    public boolean isTraversable(Edge edge) {
        return !excluded.contains(edge.to().id()) && delegate.isTraversable(edge);
    }

    @Override
    public double edgeCost(Edge edge) {
        return delegate.edgeCost(edge);
    }

    @Override
    public double minCostPerMetre() {
        return delegate.minCostPerMetre();
    }

    @Override
    public boolean isPushing(Edge edge) {
        return delegate.isPushing(edge);
    }

    @Override
    public double maxPushM() {
        return delegate.maxPushM();
    }

    @Override
    public RoutingProfile withoutObstacles() {
        return delegate.withoutObstacles();
    }

    @Override
    public String toString() {
        return delegate.toString();
    }
}
