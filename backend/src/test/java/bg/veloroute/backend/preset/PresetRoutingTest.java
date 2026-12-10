package bg.veloroute.backend.preset;

import bg.veloroute.backend.TestGraphs;
import bg.veloroute.backend.graph.RoadNetwork;
import bg.veloroute.backend.routing.BikeType;
import bg.veloroute.backend.routing.LatLon;
import bg.veloroute.backend.routing.RouteResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PresetRoutingTest {

    private static final RoadNetwork GRID = RoadNetwork.of(TestGraphs.grid());

    private static LatLon at(int row, int col) {
        double[] p = TestGraphs.point(row, col);
        return new LatLon(p[0], p[1]);
    }

    @Test
    void routesThroughEveryWaypointInOrder() {
        RouteResult result = PresetRouting.route(GRID, "Climb", BikeType.MOUNTAIN,
                List.of(at(0, 0), at(14, 14), at(0, 14)));
        // 28 blocks to the far corner, 14 back down: no shortcut can skip the middle waypoint.
        assertEquals(42 * TestGraphs.BLOCK_M, result.route().distanceM(), 5); // blocks are about 200 m
        assertTrue(result.route().ascentM() > 10);
        assertEquals(BikeType.MOUNTAIN, result.bike());
        assertTrue(result.pushing());
    }

    @Test
    void aWaypointOffTheMapIsReportedByName() {
        var e = assertThrows(PresetRoutingException.class, () -> PresetRouting.route(GRID, "Too far",
                BikeType.CITY, List.of(at(0, 0), new LatLon(42.9, 23.6))));
        assertTrue(e.getMessage().startsWith("Too far: waypoint 42.9,23.6 is outside the map"), e.getMessage());
    }

    @Test
    void waypointsOnTheSameCornerAreAMistake() {
        var e = assertThrows(PresetRoutingException.class, () -> PresetRouting.route(GRID, "Nowhere",
                BikeType.CITY, List.of(at(3, 3), at(3, 3))));
        assertTrue(e.getMessage().contains("only 0 m long"), e.getMessage());
    }
}
