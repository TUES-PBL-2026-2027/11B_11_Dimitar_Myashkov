package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.profile.BikeProfile;
import bg.veloroute.core.profile.CityProfile;
import bg.veloroute.core.profile.RoutingProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static bg.veloroute.core.TestGeo.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The profile's pushing limit ({@link BikeProfile#MAX_PUSH_M} per stretch) is exact in both path finders. */
class PushingLimitTest {

    private static final RoutingProfile CITY = new CityProfile(true);

    static Stream<PathFinder> pathFinders() {
        return Stream.of(new AStarPathFinder(), new DijkstraPathFinder());
    }

    private static Edge footway(Node a, Node b) {
        return Edge.between(a, b).wayType(WayType.FOOTWAY).build();
    }

    private static Edge street(Node a, Node b) {
        return Edge.between(a, b).build();
    }

    @ParameterizedTest
    @MethodSource("pathFinders")
    void aShortFootwayShortcutIsPushed(PathFinder finder) {
        // 40 m footway vs a 2 × 250 m street around it: pushing ×3 = 120 m-cost, cheaper than 500 m.
        Node a = node(1, 0, 0);
        Node b = node(2, 0, 40);
        Node c = node(3, 248, 20);
        Graph graph = Graph.builder()
                .addTwoWay(footway(a, b)).addTwoWay(street(a, c)).addTwoWay(street(c, b)).build();

        assertEquals(List.of(a, b), finder.findPath(graph, a, b, CITY).orElseThrow().nodes());
    }

    @ParameterizedTest
    @MethodSource("pathFinders")
    void aFootwayStretchLongerThanTheLimitIsNotUsedEvenWhenSplitIntoShortEdges(PathFinder finder) {
        // 3 × 20 m = 60 m of footway; the street around is 2 × 250 m.
        Node a = node(1, 0, 0);
        Node f1 = node(2, 0, 20);
        Node f2 = node(3, 0, 40);
        Node b = node(4, 0, 60);
        Node c = node(5, 248, 30);
        Graph graph = Graph.builder()
                .addTwoWay(footway(a, f1)).addTwoWay(footway(f1, f2)).addTwoWay(footway(f2, b))
                .addTwoWay(street(a, c)).addTwoWay(street(c, b)).build();

        Route route = finder.findPath(graph, a, b, CITY).orElseThrow();

        assertEquals(List.of(a, c, b), route.nodes());
    }

    @ParameterizedTest
    @MethodSource("pathFinders")
    void ridingBetweenTwoShortStretchesStartsTheCountAgain(PathFinder finder) {
        // 30 m footway, 10 m street, 30 m footway: 60 m of pushing, but never more than 30 m in one go.
        Node a = node(1, 0, 0);
        Node f1 = node(2, 0, 30);
        Node f2 = node(3, 0, 40);
        Node b = node(4, 0, 70);
        Node c = node(5, 400, 35);
        Graph graph = Graph.builder()
                .addTwoWay(footway(a, f1)).addTwoWay(street(f1, f2)).addTwoWay(footway(f2, b))
                .addTwoWay(street(a, c)).addTwoWay(street(c, b)).build();

        assertEquals(List.of(a, f1, f2, b), finder.findPath(graph, a, b, CITY).orElseThrow().nodes());
    }

    @ParameterizedTest
    @MethodSource("pathFinders")
    void keepsAMoreExpensiveWayToANodeThatLeavesPushingAllowance(PathFinder finder) {
        // The cheapest way to x pushes 40 m; from x, 20 m more pushing reaches b (60 m: too much).
        // A dearer, ridden way to x (via r) leaves the full allowance, so a → r → x → b is the route.
        // b is on a street (to e), so the last stretch is not exempt from the limit.
        Node a = node(1, 0, 0);
        Node x = node(2, 0, 40);
        Node r = node(3, 60, 20);
        Node b = node(4, 0, 60);
        Node e = node(5, 0, 160);
        Graph graph = Graph.builder()
                .addTwoWay(footway(a, x))
                .addTwoWay(street(a, r)).addTwoWay(street(r, x))
                .addTwoWay(footway(x, b))
                .addTwoWay(street(b, e))
                .build();

        Route route = finder.findPath(graph, a, b, CITY).orElseThrow();

        assertEquals(List.of(a, r, x, b), route.nodes());
    }

    @Test
    void aLongPushBetweenTwoRideableEndsIsNotAllowed() {
        // a and b are on streets; the only link between them is 80 m of footway.
        Node a0 = node(1, 0, -100);
        Node a = node(2, 0, 0);
        Node b = node(3, 0, 80);
        Node b0 = node(4, 0, 180);
        Graph graph = Graph.builder()
                .addTwoWay(street(a0, a)).addTwoWay(footway(a, b)).addTwoWay(street(b, b0)).build();

        assertTrue(new AStarPathFinder().findPath(graph, a, b, CITY).isEmpty());
    }

    @ParameterizedTest
    @MethodSource("pathFinders")
    void pushingOutOfAFootwayAtTheStartHasNoLimit(PathFinder finder) {
        // The start s is only on a footway: 80 m of pushing to reach the street is allowed.
        Node s = node(1, 0, 0);
        Node c = node(2, 0, 80);
        Node b = node(3, 0, 300);
        Graph graph = Graph.builder().addTwoWay(footway(s, c)).addTwoWay(street(c, b)).build();

        assertEquals(List.of(s, c, b), finder.findPath(graph, s, b, CITY).orElseThrow().nodes());
    }

    @ParameterizedTest
    @MethodSource("pathFinders")
    void pushingIntoAFootwayAtTheEndHasNoLimit(PathFinder finder) {
        Node a = node(1, 0, 0);
        Node c = node(2, 0, 220);
        Node g = node(3, 0, 300);
        Graph graph = Graph.builder().addTwoWay(street(a, c)).addTwoWay(footway(c, g)).build();

        assertEquals(List.of(a, c, g), finder.findPath(graph, a, g, CITY).orElseThrow().nodes());
    }

    @ParameterizedTest
    @MethodSource("pathFinders")
    void afterGoingOverTheLimitTheRouteNeverRidesAgain(PathFinder finder) {
        // The destination g is only on a footway, so the last stretch is exempt. The short way
        // pushes 80 m (c → d) mid-route and then rides d → e, which is not allowed; the route has
        // to take the street around (a → f → e) and push only the last 10 m.
        Node a = node(1, 0, 0);
        Node c = node(2, 0, 20);
        Node d = node(3, 0, 100);
        Node e = node(4, 0, 120);
        Node g = node(5, 0, 130);
        Node f = node(6, 300, 60);
        Graph graph = Graph.builder()
                .addTwoWay(street(a, c)).addTwoWay(footway(c, d)).addTwoWay(street(d, e)).addTwoWay(footway(e, g))
                .addTwoWay(street(a, f)).addTwoWay(street(f, e))
                .build();

        assertEquals(List.of(a, f, e, g), finder.findPath(graph, a, g, CITY).orElseThrow().nodes());
    }

    @Test
    void aTripEntirelyOnFootwaysIsAllowed() {
        // Both ends are only on footways: the whole trip is one exempt stretch of pushing.
        Node a = node(1, 0, 0);
        Node b = node(2, 0, 80);
        Graph graph = Graph.builder().addTwoWay(footway(a, b)).build();

        assertEquals(List.of(a, b), new AStarPathFinder().findPath(graph, a, b, CITY).orElseThrow().nodes());
    }

    @Test
    void obstacleAwareProfilesKeepTheLimit() {
        assertEquals(BikeProfile.MAX_PUSH_M, CITY.avoiding(List.of()).maxPushM());
        Node a = node(1, 0, 0);
        Node b = node(2, 0, 10);
        assertTrue(CITY.avoiding(List.of()).isPushing(footway(a, b)));
    }
}
