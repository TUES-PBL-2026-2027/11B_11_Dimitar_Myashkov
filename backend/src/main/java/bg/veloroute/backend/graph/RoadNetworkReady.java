package bg.veloroute.backend.graph;

/**
 * Published when a road network has been put into service: after loading {@code graph.bin}, or when a
 * test puts in a hand-built graph. Listeners run on the thread that loaded it, after readiness is UP.
 */
public record RoadNetworkReady(RoadNetwork network) {
}
