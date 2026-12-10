package bg.veloroute.backend.graph;

import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.stereotype.Component;

/** Health contributor "graph": UP once the road graph is in memory. Part of the readiness group. */
@Component("graph")
public class GraphHealthIndicator extends AbstractHealthIndicator {

    private final GraphService graphService;

    public GraphHealthIndicator(GraphService graphService) {
        this.graphService = graphService;
    }

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        var network = graphService.network();
        if (network.isPresent()) {
            builder.up()
                    .withDetail("nodes", network.get().graph().nodeCount())
                    .withDetail("edges", network.get().graph().edgeCount());
        } else {
            builder.outOfService().withDetail("state", graphService.state());
            graphService.error().ifPresent(error -> builder.withDetail("error", error));
        }
    }
}
