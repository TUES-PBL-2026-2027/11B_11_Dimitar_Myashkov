package bg.veloroute.core.profile;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.obstacle.Obstacle;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** Wraps a profile and closes edges blocked by active obstacles (Decorator pattern). */
final class ObstacleAwareProfile implements RoutingProfile {

    private final RoutingProfile delegate;
    private final List<Obstacle> activeObstacles;

    ObstacleAwareProfile(RoutingProfile delegate, Collection<Obstacle> obstacles) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.activeObstacles = obstacles.stream().filter(Obstacle::isActive).toList();
    }

    @Override
    public String name() {
        return delegate.name();
    }

    @Override
    public boolean isTraversable(Edge edge) {
        if (!delegate.isTraversable(edge)) {
            return false;
        }
        for (Obstacle obstacle : activeObstacles) {
            if (obstacle.blocks(edge)) {
                return false;
            }
        }
        return true;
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
}
