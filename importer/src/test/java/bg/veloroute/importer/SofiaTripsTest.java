package bg.veloroute.importer;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.GraphFile;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.profile.Profiles;
import bg.veloroute.core.profile.RoutingProfile;
import bg.veloroute.core.routing.Route;
import bg.veloroute.core.routing.Router;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Real Sofia trips where a walking route uses stairs, routed on the imported {@code data/graph.bin}.
 * Each trip checks that a pedestrian-style route still uses stairs (so the trip still tests something)
 * and that no bike route does. Skipped when the graph has not been built (it is not in git).
 */
class SofiaTripsTest {

    private static final Path GRAPH = Path.of("..", "data", "graph.bin");

    private static Router router;

    /** Like a pedestrian: every way except motorways, cost = length. Stairs are allowed. */
    private record Walking() implements RoutingProfile {
        @Override public String name() { return "walking"; }
        @Override public boolean isTraversable(Edge edge) { return edge.wayType() != WayType.MOTORWAY; }
        @Override public double edgeCost(Edge edge) { return edge.lengthM(); }
        @Override public double minCostPerMetre() { return 1.0; }
    }

    @BeforeAll
    static void loadGraph() throws IOException {
        assumeTrue(Files.exists(GRAPH), "data/graph.bin not built; skipping");
        Graph graph = GraphFile.read(GRAPH);
        router = new Router(graph);
    }

    /**
     * Метростанция Младост 1 → ТУЕС (ул. Владимир Пашов 2). Walking uses 5 flights of stairs: one at
     * the station exit, four by ул. Йерусалим and СБАЛОЗ. Bike routes: city 1.39 km, strict 1.27 km.
     */
    @Test
    void mladost1MetroToTues() {
        assertBikeRoutesAvoidStairs("Младост 1 → ТУЕС", 42.65299, 23.37334, 42.66225, 23.37332, 2000);
    }

    private static void assertBikeRoutesAvoidStairs(String trip, double fromLat, double fromLon,
                                                    double toLat, double toLon, double maxBikeM) {
        Route walking = route(trip, fromLat, fromLon, toLat, toLon, new Walking());
        assertTrue(stairsM(walking) > 0,
                trip + ": the walking route no longer uses stairs (OSM changed?), so this trip tests nothing");

        for (boolean pushing : new boolean[] {true, false}) {
            String label = trip + (pushing ? " (city)" : " (city, strict)");
            Route bike = route(label, fromLat, fromLon, toLat, toLon, Profiles.create("city", pushing));
            assertTrue(stairsM(bike) == 0, label + ": uses " + Math.round(stairsM(bike)) + " m of stairs");
            assertTrue(bike.distanceM() <= maxBikeM,
                    label + ": " + Math.round(bike.distanceM()) + " m, expected at most " + Math.round(maxBikeM));
        }
    }

    private static Route route(String label, double fromLat, double fromLon, double toLat, double toLon,
                               RoutingProfile profile) {
        return router.route(fromLat, fromLon, toLat, toLon, profile)
                .orElseThrow(() -> new AssertionError(label + ": no route"));
    }

    private static double stairsM(Route route) {
        return route.edges().stream()
                .filter(edge -> edge.wayType() == WayType.STEPS)
                .mapToDouble(Edge::lengthM)
                .sum();
    }
}
