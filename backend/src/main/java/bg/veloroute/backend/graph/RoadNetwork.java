package bg.veloroute.backend.graph;

import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.routing.Router;
import bg.veloroute.core.routing.TripPlanner;

import java.util.Objects;

/** The loaded graph and the routing objects built on it; shared by all requests (thread-safe). */
public record RoadNetwork(Graph graph, MapArea area, Router router, TripPlanner tripPlanner) {

    public RoadNetwork {
        Objects.requireNonNull(graph, "graph");
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(router, "router");
        Objects.requireNonNull(tripPlanner, "tripPlanner");
    }

    public static RoadNetwork of(Graph graph) {
        Router router = new Router(graph);
        return new RoadNetwork(graph, MapArea.of(graph), router, new TripPlanner(graph, router));
    }
}
