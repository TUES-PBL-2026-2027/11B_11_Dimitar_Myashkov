package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.profile.CityProfile;
import bg.veloroute.core.profile.RoutingProfile;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.IntBinaryOperator;

import static bg.veloroute.core.TestGeo.lat;
import static bg.veloroute.core.TestGeo.lon;
import static bg.veloroute.core.TestGeo.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TripPlannerTest {

    private static final int SIZE = 15;
    private static final double BLOCK_M = 200;
    private static final RoutingProfile CITY = new CityProfile(true);

    /** A SIZE × SIZE street grid with 200 m blocks; node id = row × 100 + column + 1. */
    private static Graph.Builder grid(IntBinaryOperator elevation) {
        Graph.Builder builder = Graph.builder();
        Node[][] nodes = new Node[SIZE][SIZE];
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                nodes[r][c] = node(id(r, c), r * BLOCK_M, c * BLOCK_M, elevation.applyAsInt(r, c));
            }
        }
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (c + 1 < SIZE) {
                    builder.addTwoWay(Edge.between(nodes[r][c], nodes[r][c + 1]).build());
                }
                if (r + 1 < SIZE) {
                    builder.addTwoWay(Edge.between(nodes[r][c], nodes[r + 1][c]).build());
                }
            }
        }
        return builder;
    }

    private static long id(int row, int col) {
        return row * 100L + col + 1;
    }

    private static double latOf(int row) {
        return lat(row * BLOCK_M);
    }

    private static double lonOf(int col) {
        return lon(col * BLOCK_M);
    }

    private static final Graph FLAT = grid((r, c) -> 600).build();

    /** Every node at most once, except the allowed ones at most twice; no stairs. */
    private static void assertCircleFree(Trip trip, Set<Long> allowedTwice) {
        Map<Long, Integer> visits = new HashMap<>();
        for (Node n : trip.route().nodes()) {
            visits.merge(n.id(), 1, Integer::sum);
        }
        visits.forEach((id, count) -> assertTrue(count <= (allowedTwice.contains(id) ? 2 : 1),
                "node " + id + " visited " + count + " times"));
        assertTrue(trip.route().edges().stream().noneMatch(e -> e.wayType() == WayType.STEPS), "uses stairs");
    }

    @Test
    void aToBRidesTheWantedLengthAndEndsAtB() {
        TripPlanner planner = new TripPlanner(FLAT);

        List<Trip> trips = planner.aToB(latOf(7), lonOf(4), latOf(7), lonOf(8), 4000, Hilliness.FLAT, CITY);

        assertFalse(trips.isEmpty());
        Trip best = trips.getFirst();
        assertTrue(best.withinTolerance(), "length " + best.lengthM());
        assertEquals(id(7, 4), best.route().start().id());
        assertEquals(id(7, 8), best.route().end().id());
        trips.forEach(t -> assertCircleFree(t, Set.of()));
    }

    @Test
    void aToBNeverGetsShorterThanTheShortestRoute() {
        List<Trip> trips = new TripPlanner(FLAT).aToB(latOf(7), lonOf(4), latOf(7), lonOf(8), 300,
                Hilliness.FLAT, CITY);

        assertEquals(800, trips.getFirst().lengthM(), 1);
    }

    @Test
    void loopStartsAndEndsAtHomeWithoutRepeatingAnything() {
        List<Trip> trips = new TripPlanner(FLAT).loop(latOf(7), lonOf(7), 5000, Hilliness.FLAT, CITY);

        assertFalse(trips.isEmpty());
        Trip best = trips.getFirst();
        assertTrue(best.withinTolerance(), "length " + best.lengthM());
        assertEquals(id(7, 7), best.route().start().id());
        assertEquals(id(7, 7), best.route().end().id());
        trips.forEach(t -> assertCircleFree(t, Set.of(id(7, 7))));
    }

    @Test
    void roundTripPassesTheStopAndComesBackAnotherWay() {
        List<Trip> trips = new TripPlanner(FLAT).roundTrip(latOf(3), lonOf(3), latOf(6), lonOf(9), 6000,
                Hilliness.FLAT, CITY);

        assertFalse(trips.isEmpty());
        for (Trip trip : trips) {
            assertEquals(id(3, 3), trip.route().start().id());
            assertEquals(id(3, 3), trip.route().end().id());
            assertTrue(trip.route().nodes().stream().anyMatch(n -> n.id() == id(6, 9)), "misses the stop");
            assertCircleFree(trip, Set.of(id(3, 3)));
        }
        assertTrue(trips.getFirst().withinTolerance(), "length " + trips.getFirst().lengthM());
    }

    @Test
    void noTripEverRepeatsAStreetOrJunction() {
        // Random homes, stops and targets on a grid with a few flights of stairs.
        Graph.Builder builder = grid((r, c) -> 600);
        Node a = node(id(2, 2), 2 * BLOCK_M, 2 * BLOCK_M, 600);
        Node b = node(id(3, 3), 3 * BLOCK_M, 3 * BLOCK_M, 600);
        Node c = node(id(10, 5), 10 * BLOCK_M, 5 * BLOCK_M, 600);
        Node d = node(id(11, 6), 11 * BLOCK_M, 6 * BLOCK_M, 600);
        builder.addTwoWay(Edge.between(a, b).wayType(WayType.STEPS).build())
                .addTwoWay(Edge.between(c, d).wayType(WayType.STEPS).build());
        TripPlanner planner = new TripPlanner(builder.build());
        Random random = new Random(7);
        int checked = 0;

        for (int i = 0; i < 12; i++) {
            int r1 = 2 + random.nextInt(SIZE - 4);
            int c1 = 2 + random.nextInt(SIZE - 4);
            int r2 = 2 + random.nextInt(SIZE - 4);
            int c2 = 2 + random.nextInt(SIZE - 4);
            double target = 2000 + random.nextInt(6000);
            for (Trip trip : planner.loop(latOf(r1), lonOf(c1), target, Hilliness.FLAT, CITY)) {
                assertCircleFree(trip, Set.of(id(r1, c1)));
                checked++;
            }
            if (r1 != r2 || c1 != c2) {
                for (Trip trip : planner.aToB(latOf(r1), lonOf(c1), latOf(r2), lonOf(c2), target, Hilliness.FLAT, CITY)) {
                    assertCircleFree(trip, Set.of());
                    checked++;
                }
                for (Trip trip : planner.roundTrip(latOf(r1), lonOf(c1), latOf(r2), lonOf(c2), target,
                        Hilliness.FLAT, CITY)) {
                    assertCircleFree(trip, Set.of(id(r1, c1)));
                    checked++;
                }
            }
        }
        assertTrue(checked >= 60, "only " + checked + " trips were planned");
    }

    @Test
    void aHomeOnADeadEndRidesTheDeadEndOutAndBackOnly() {
        // Home is 300 m down a dead-end street off the grid's west edge.
        Node junction = node(id(7, 0), 7 * BLOCK_M, 0, 600);
        Node middle = node(9001, 7 * BLOCK_M, -150, 600);
        Node home = node(9002, 7 * BLOCK_M, -300, 600);
        Graph graph = grid((r, c) -> 600)
                .addTwoWay(Edge.between(home, middle).build())
                .addTwoWay(Edge.between(middle, junction).build())
                .build();

        List<Trip> trips = new TripPlanner(graph).loop(home.lat(), home.lon(), 4000, Hilliness.FLAT, CITY);

        assertFalse(trips.isEmpty());
        for (Trip trip : trips) {
            assertEquals(home.id(), trip.route().start().id());
            assertEquals(home.id(), trip.route().end().id());
            assertCircleFree(trip, Set.of(home.id(), middle.id(), junction.id()));
        }
    }

    @Test
    void aHomeOnAOneWayStreetIsNotADeadEnd() {
        // Home is mid-block on a one-way carriageway (like one side of a divided boulevard): it has
        // a single way out, ahead, but is not a dead end - it is reached from behind.
        Node west = node(id(7, 7), 7 * BLOCK_M, 7 * BLOCK_M, 600);
        Node home = node(9100, 7 * BLOCK_M + 20, 7.5 * BLOCK_M, 600);
        Node east = node(id(7, 8), 7 * BLOCK_M, 8 * BLOCK_M, 600);
        Graph graph = grid((r, c) -> 600)
                .addEdge(Edge.between(west, home).build())
                .addEdge(Edge.between(home, east).build())
                .build();

        List<Trip> trips = new TripPlanner(graph).roundTrip(home.lat(), home.lon(), latOf(3), lonOf(10), 4000,
                Hilliness.FLAT, CITY);

        assertFalse(trips.isEmpty());
        trips.forEach(t -> assertCircleFree(t, Set.of(home.id())));
    }

    @Test
    void hillyLoopsClimbMoreThanFlatOnes() {
        // The east half of the grid rises 12 m per block; the west half is flat.
        Graph hills = grid((r, c) -> 600 + Math.max(0, c - 7) * 12).build();
        TripPlanner planner = new TripPlanner(hills);

        Trip flat = planner.loop(latOf(7), lonOf(7), 4000, Hilliness.FLAT, CITY).getFirst();
        Trip hilly = planner.loop(latOf(7), lonOf(7), 4000, Hilliness.HILLY, CITY).getFirst();

        assertTrue(hilly.climbPerKm() > flat.climbPerKm(),
                "hilly " + hilly.climbPerKm() + " m/km vs flat " + flat.climbPerKm() + " m/km");
        assertTrue(Hilliness.FLAT.matches(flat.climbPerKm()), "flat climbs " + flat.climbPerKm());
    }

    @Test
    void alternativesAreClearlyDifferent() {
        List<Trip> trips = new TripPlanner(FLAT).loop(latOf(7), lonOf(7), 5000, Hilliness.FLAT, CITY);

        assertTrue(trips.size() >= 2, "only " + trips.size() + " alternative(s)");
        for (int i = 0; i < trips.size(); i++) {
            for (int j = 0; j < i; j++) {
                assertTrue(sharedShare(trips.get(i), trips.get(j)) <= TripPlanner.MAX_SHARED);
            }
        }
    }

    private static double sharedShare(Trip trip, Trip other) {
        Set<String> keys = new HashSet<>();
        for (Edge e : other.route().edges()) {
            keys.add(Math.min(e.from().id(), e.to().id()) + "-" + Math.max(e.from().id(), e.to().id()));
        }
        double shared = trip.route().edges().stream()
                .filter(e -> keys.contains(Math.min(e.from().id(), e.to().id()) + "-" + Math.max(e.from().id(), e.to().id())))
                .mapToDouble(Edge::lengthM).sum();
        return shared / trip.lengthM();
    }
}
