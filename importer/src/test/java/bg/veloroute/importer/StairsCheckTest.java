package bg.veloroute.importer;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.profile.BikeProfile;
import bg.veloroute.core.profile.Profiles;
import org.junit.jupiter.api.Test;

import java.util.List;

import static bg.veloroute.importer.TestOsm.lat;
import static bg.veloroute.importer.TestOsm.lon;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StairsCheckTest {

    private static final List<BikeProfile> CITY = List.of(Profiles.create("city", true));

    private static Node node(long id, double northM, double eastM) {
        return new Node(id, lat(northM), lon(eastM), 600);
    }

    private static Edge steps(Node a, Node b) {
        return Edge.between(a, b).wayType(WayType.STEPS).build();
    }

    @Test
    void routesAroundAShortcutWithoutUsingIt() {
        // 50 m of stairs between a and b, and a 2 × 106 m street around them through c.
        Node a = node(1, 0, 0);
        Node b = node(2, 0, 50);
        Node c = node(3, 100, 25);
        Graph graph = Graph.builder()
                .addTwoWay(Edge.between(a, c).build())
                .addTwoWay(Edge.between(c, b).build())
                .addTwoWay(steps(a, b))
                .build();

        StairsCheck.Report report = StairsCheck.run(graph, CITY);

        assertEquals(1, report.results().size());
        StairsCheck.Result result = report.results().getFirst();
        assertEquals(50, result.flight().stairsM(), 0.5);
        assertEquals(StairsCheck.Outcome.DETOUR, result.outcome());
        assertEquals(2 * Math.hypot(100, 25) - 50, result.detourM(), 1);
        assertEquals(0, report.stairsUsed());
        assertFalse(result.flagged());
    }

    @Test
    void aFlightMadeOfSeveralEdgesIsOneFlightBetweenItsOuterEnds() {
        Node a = node(1, 0, 0);
        Node s1 = node(2, 0, 20);
        Node s2 = node(3, 0, 40);
        Node b = node(4, 0, 60);
        Node c = node(5, 50, 30);
        Graph graph = Graph.builder()
                .addTwoWay(steps(a, s1))
                .addTwoWay(steps(s1, s2))
                .addTwoWay(steps(s2, b))
                .addTwoWay(Edge.between(a, c).build())
                .addTwoWay(Edge.between(c, b).build())
                .build();

        StairsCheck.Flights flights = StairsCheck.findFlights(graph);

        assertEquals(1, flights.flights().size());
        StairsCheck.Flight flight = flights.flights().getFirst();
        assertEquals(60, flight.stairsM(), 0.5);
        assertEquals(List.of(1L, 4L), List.of(flight.a().id(), flight.b().id()).stream().sorted().toList());
    }

    @Test
    void stairsThatLeadNowhereAreDeadEnds() {
        Node a = node(1, 0, 0);
        Node b = node(2, 0, 100);
        Node top = node(3, 30, 0);
        Graph graph = Graph.builder()
                .addTwoWay(Edge.between(a, b).build())
                .addTwoWay(steps(a, top))
                .build();

        StairsCheck.Flights flights = StairsCheck.findFlights(graph);

        assertTrue(flights.flights().isEmpty());
        assertEquals(1, flights.deadEnds());
    }

    @Test
    void stairsThatAreTheOnlyLinkToABigAreaAreFlagged() {
        // A street, and a 600 m path network (think: underpass) reached only by stairs.
        Node a = node(1, 0, 0);
        Node c = node(2, 0, 100);
        Node d = node(3, 30, 100);
        Node e = node(4, 30, 400);
        Node f = node(5, 330, 400);
        Graph graph = Graph.builder()
                .addTwoWay(Edge.between(a, c).build())
                .addTwoWay(steps(c, d))
                .addTwoWay(Edge.between(d, e).build())
                .addTwoWay(Edge.between(e, f).build())
                .build();

        StairsCheck.Report report = StairsCheck.run(graph, CITY);

        StairsCheck.Result result = report.results().getFirst();
        assertEquals(StairsCheck.Outcome.ONLY_LINK, result.outcome());
        assertEquals(100, result.islandM(), 1); // the smaller side: the street
        assertFalse(result.flagged(), "a 100 m street behind stairs is normal");
        assertTrue(StairsCheck.flaggedGeoJson(report).contains("\"features\":[]"));
    }

    @Test
    void anEndOnFootwaysIsNotRideableInStrictMode() {
        // a is reached only by a 39 m footway (within the pushing limit) or the stairs.
        Node a = node(1, 0, 0);
        Node b = node(2, 0, 50);
        Node c = node(3, 30, 25);
        Graph graph = Graph.builder()
                .addTwoWay(Edge.between(a, c).wayType(WayType.FOOTWAY).build())
                .addTwoWay(Edge.between(c, b).build())
                .addTwoWay(steps(a, b))
                .build();

        StairsCheck.Report report = StairsCheck.run(graph,
                List.of(Profiles.create("city", true), Profiles.create("city", false)));

        assertEquals(StairsCheck.Outcome.DETOUR, report.results().get(0).outcome());
        assertEquals(StairsCheck.Outcome.END_NOT_RIDEABLE, report.results().get(1).outcome());
    }

    @Test
    void oneWayStreetsWithNoWayBackAreFlagged() {
        // The street around the stairs runs only from b to a, so a → b has no route.
        Node a = node(1, 0, 0);
        Node b = node(2, 0, 50);
        Node c = node(3, 100, 25);
        Graph graph = Graph.builder()
                .addEdge(Edge.between(b, c).build())
                .addEdge(Edge.between(c, a).build())
                .addTwoWay(steps(a, b))
                .build();

        StairsCheck.Result result = StairsCheck.run(graph, CITY).results().getFirst();

        assertEquals(StairsCheck.Outcome.NO_ROUTE, result.outcome());
        assertTrue(result.flagged());
    }
}
