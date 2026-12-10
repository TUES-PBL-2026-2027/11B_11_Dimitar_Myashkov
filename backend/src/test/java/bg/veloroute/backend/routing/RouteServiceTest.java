package bg.veloroute.backend.routing;

import bg.veloroute.backend.TestGraphs;
import bg.veloroute.backend.graph.GraphNotReadyException;
import bg.veloroute.backend.graph.GraphProperties;
import bg.veloroute.backend.graph.GraphService;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.routing.Hilliness;
import bg.veloroute.core.routing.Trip;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteServiceTest {

    private GraphService graphService;
    private RouteService service;

    @BeforeEach
    void setUp() {
        graphService = new GraphService(new GraphProperties(Path.of("unused.bin"), false));
        service = new RouteService(graphService);
    }

    @Test
    void notReadyUntilAGraphIsLoaded() {
        assertEquals(GraphService.State.LOADING, graphService.state());
        assertThrows(GraphNotReadyException.class, () -> service.route(request(point(0, 0), point(1, 1), true)));
    }

    @Test
    void goesAroundTheStairsShortcut() {
        graphService.use(TestGraphs.grid());
        RouteResult result = service.route(request(point(0, 0), point(1, 1), true));
        assertTrue(result.route().edges().stream().noneMatch(e -> e.wayType() == WayType.STEPS));
        assertEquals(2 * TestGraphs.BLOCK_M, result.route().distanceM(), 1);
    }

    @Test
    void rejectsPointsOutsideTheMap() {
        graphService.use(TestGraphs.grid());
        LatLon plovdiv = new LatLon(42.1354, 24.7453);
        var e = assertThrows(OutsideMapException.class, () -> service.route(request(point(0, 0), plovdiv, true)));
        assertTrue(e.getMessage().startsWith("Destination"), e.getMessage());
    }

    @Test
    void noRouteSaysWhetherPushingCouldHelp() {
        graphService.use(TestGraphs.grid());
        LatLon trap = latLon(TestGraphs.trap());
        var strict = assertThrows(NoRouteException.class, () -> service.route(request(point(0, 0), trap, false)));
        assertTrue(strict.pushingWouldHelp());
        var withPushing = assertThrows(NoRouteException.class, () -> service.route(request(point(0, 0), trap, true)));
        assertFalse(withPushing.pushingWouldHelp());
    }

    @Test
    void loopOfAboutTheWantedLength() {
        graphService.use(TestGraphs.grid());
        List<Trip> trips = service.trip(new TripRequest(point(7, 7), null, null, 4, Hilliness.FLAT, BikeType.CITY, true));
        assertFalse(trips.isEmpty());
        assertTrue(trips.size() <= 3);
        assertTrue(trips.getFirst().withinTolerance(), "length " + trips.getFirst().lengthM());
    }

    @Test
    void parallelRequestsGetTheSameRoutesAsOneAtATime() throws Exception {
        graphService.use(TestGraphs.grid());
        List<RouteRequest> requests = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            requests.add(request(point(i % 15, (i * 7) % 15), point((i * 3) % 15, 14 - i % 15), i % 2 == 0));
        }
        List<Double> sequential = requests.stream().map(r -> service.route(r).route().distanceM()).toList();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            List<java.util.concurrent.Future<Double>> parallel = requests.stream()
                    .map(r -> pool.submit(() -> service.route(r).route().distanceM()))
                    .toList();
            for (int i = 0; i < requests.size(); i++) {
                assertEquals(sequential.get(i), parallel.get(i).get(), "request " + i);
            }
        }
    }

    private static RouteRequest request(LatLon from, LatLon to, boolean pushing) {
        return new RouteRequest(from, to, BikeType.CITY, pushing);
    }

    private static LatLon point(int row, int col) {
        return latLon(TestGraphs.point(row, col));
    }

    private static LatLon latLon(double[] p) {
        return new LatLon(p[0], p[1]);
    }
}
