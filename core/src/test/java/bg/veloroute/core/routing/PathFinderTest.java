package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Barrier;
import bg.veloroute.core.graph.BikeAccess;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.Surface;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.obstacle.Obstacle;
import bg.veloroute.core.obstacle.ObstacleStatus;
import bg.veloroute.core.obstacle.ObstacleType;
import bg.veloroute.core.profile.CargoProfile;
import bg.veloroute.core.profile.CityProfile;
import bg.veloroute.core.profile.MountainProfile;
import bg.veloroute.core.profile.RoutingProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Stream;

import static bg.veloroute.core.TestGeo.lat;
import static bg.veloroute.core.TestGeo.lon;
import static bg.veloroute.core.TestGeo.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PathFinderTest {

    private final PathFinder aStar = new AStarPathFinder();
    private final CityProfile city = new CityProfile();

    //   A ──steps (50 m)── B
    //   │                  │
    //   C ──── street ──── D
    private final Node a = node(1, 0, 0);
    private final Node b = node(2, 0, 50);
    private final Node c = node(3, -100, 0);
    private final Node d = node(4, -100, 50);

    private Graph stairsOrDetour() {
        return Graph.builder()
                .addTwoWay(Edge.between(a, b).wayType(WayType.STEPS).build())
                .addTwoWay(Edge.between(a, c).build())
                .addTwoWay(Edge.between(c, d).build())
                .addTwoWay(Edge.between(d, b).build())
                .build();
    }

    @Test
    void takesTheDetourInsteadOfTheStairs() {
        Route route = aStar.findPath(stairsOrDetour(), a, b, city).orElseThrow();

        assertEquals(List.of(a, c, d, b), route.nodes());
        assertTrue(route.edges().stream().noneMatch(e -> e.wayType() == WayType.STEPS));
        assertEquals(250, route.distanceM(), 0.5);
    }

    @Test
    void noRouteWhenOnlyStairsConnect() {
        Graph graph = Graph.builder().addTwoWay(Edge.between(a, b).wayType(WayType.STEPS).build()).build();
        assertTrue(aStar.findPath(graph, a, b, city).isEmpty());
    }

    @Test
    void routeToItselfHasNoEdges() {
        Route route = aStar.findPath(stairsOrDetour(), a, a, city).orElseThrow();
        assertTrue(route.edges().isEmpty());
        assertEquals(a, route.end());
    }

    @Test
    void prefersSlightlyLongerCyclewayOverBoulevard() {
        // Boulevard straight east 500 m vs. a cycleway that bends north: about 540 m.
        Node start = node(1, 0, 0);
        Node end = node(2, 0, 500);
        Node bend = node(3, 100, 250);
        Graph graph = Graph.builder()
                .addTwoWay(Edge.between(start, end).wayType(WayType.MAJOR_ROAD).build())
                .addTwoWay(Edge.between(start, bend).wayType(WayType.CYCLEWAY).build())
                .addTwoWay(Edge.between(bend, end).wayType(WayType.CYCLEWAY).build())
                .build();

        Route route = aStar.findPath(graph, start, end, city).orElseThrow();
        assertEquals(List.of(start, bend, end), route.nodes());
    }

    @Test
    void strictModeAvoidsPushingWhenADetourExists() {
        // Sidewalk A→B (40 m, push; within the 50 m limit) vs. street detour through C (≈ 302 m).
        Node start = node(1, 0, 0);
        Node end = node(2, 0, 40);
        Node far = node(3, 150, 20);
        Graph graph = Graph.builder()
                .addTwoWay(Edge.between(start, end).wayType(WayType.FOOTWAY).build())
                .addTwoWay(Edge.between(start, far).build())
                .addTwoWay(Edge.between(far, end).build())
                .build();

        assertEquals(List.of(start, far, end),
                aStar.findPath(graph, start, end, new CityProfile(false)).orElseThrow().nodes());
        // Pushing 40 m costs 120, the detour about 302: the normal mode pushes.
        assertEquals(List.of(start, end),
                aStar.findPath(graph, start, end, new CityProfile(true)).orElseThrow().nodes());
    }

    @Test
    void activeObstacleForcesADetour() {
        Graph graph = Graph.builder()
                .addTwoWay(Edge.between(a, b).build()) // short street, will be blocked
                .addTwoWay(Edge.between(a, c).build())
                .addTwoWay(Edge.between(c, d).build())
                .addTwoWay(Edge.between(d, b).build())
                .build();
        Obstacle construction = new Obstacle(lat(0), lon(25), ObstacleType.CONSTRUCTION, ObstacleStatus.ACTIVE);
        Obstacle pending = new Obstacle(lat(0), lon(25), ObstacleType.CONSTRUCTION, ObstacleStatus.PENDING);

        assertEquals(List.of(a, b), aStar.findPath(graph, a, b, city.avoiding(List.of(pending))).orElseThrow().nodes());
        assertEquals(List.of(a, c, d, b), aStar.findPath(graph, a, b, city.avoiding(List.of(construction))).orElseThrow().nodes());
    }

    @Test
    void respectsOneWayEdges() {
        Graph graph = Graph.builder().addEdge(Edge.between(a, b).build()).build();
        assertTrue(aStar.findPath(graph, a, b, city).isPresent());
        assertTrue(aStar.findPath(graph, b, a, city).isEmpty());
    }

    static Stream<RoutingProfile> profiles() {
        return Stream.of(new CityProfile(), new CityProfile(false), new MountainProfile(), new CargoProfile());
    }

    @ParameterizedTest
    @MethodSource("profiles")
    void aStarFindsRoutesAsCheapAsDijkstra(RoutingProfile profile) {
        PathFinder dijkstra = new DijkstraPathFinder();
        for (long seed = 1; seed <= 5; seed++) {
            Random random = new Random(seed);
            List<Node> nodes = new ArrayList<>();
            Graph graph = randomGrid(random, nodes);
            for (int i = 0; i < 40; i++) {
                Node from = nodes.get(random.nextInt(nodes.size()));
                Node to = nodes.get(random.nextInt(nodes.size()));
                Optional<Route> expected = dijkstra.findPath(graph, from, to, profile);
                Optional<Route> actual = aStar.findPath(graph, from, to, profile);

                assertEquals(expected.isPresent(), actual.isPresent(), "seed " + seed + ": " + from + " → " + to);
                if (expected.isPresent()) {
                    assertEquals(cost(expected.get(), profile), cost(actual.get(), profile), 1e-6,
                            "seed " + seed + ": " + from + " → " + to);
                }
            }
        }
    }

    /** A 15×15 grid, 80 m apart, with random tags, hills and missing streets. */
    private static Graph randomGrid(Random random, List<Node> nodes) {
        int size = 15;
        Node[][] grid = new Node[size][size];
        for (int row = 0; row < size; row++) {
            for (int col = 0; col < size; col++) {
                grid[row][col] = node(row * size + col, row * 80, col * 80, 550 + random.nextDouble() * 30);
                nodes.add(grid[row][col]);
            }
        }
        Graph.Builder builder = Graph.builder();
        for (int row = 0; row < size; row++) {
            for (int col = 0; col < size; col++) {
                if (col + 1 < size && random.nextDouble() < 0.85) {
                    builder.addTwoWay(randomEdge(random, grid[row][col], grid[row][col + 1]));
                }
                if (row + 1 < size && random.nextDouble() < 0.85) {
                    builder.addTwoWay(randomEdge(random, grid[row][col], grid[row + 1][col]));
                }
                if (row + 1 < size && col + 1 < size && random.nextDouble() < 0.2) {
                    builder.addEdge(randomEdge(random, grid[row][col], grid[row + 1][col + 1])); // one-way diagonal
                }
            }
        }
        return builder.build();
    }

    private static Edge randomEdge(Random random, Node from, Node to) {
        return Edge.between(from, to)
                .wayType(pick(random, WayType.values()))
                .surface(pick(random, Surface.values()))
                .bikeAccess(pick(random, BikeAccess.values()))
                .barrier(random.nextDouble() < 0.1 ? pick(random, Barrier.values()) : Barrier.NONE)
                .bikeLane(random.nextDouble() < 0.15)
                .inPark(random.nextDouble() < 0.15)
                .build();
    }

    private static <T> T pick(Random random, T[] values) {
        return values[random.nextInt(values.length)];
    }

    private static double cost(Route route, RoutingProfile profile) {
        return route.edges().stream().mapToDouble(profile::edgeCost).sum();
    }
}
