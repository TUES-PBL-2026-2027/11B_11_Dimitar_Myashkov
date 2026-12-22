package bg.veloroute.core.routing;

import bg.veloroute.core.graph.BikeAccess;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.profile.CityProfile;
import bg.veloroute.core.profile.Profiles;
import org.junit.jupiter.api.Test;

import java.util.List;

import static bg.veloroute.core.TestGeo.lat;
import static bg.veloroute.core.TestGeo.lon;
import static bg.veloroute.core.TestGeo.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouterTest {

    //   S ── sidewalk (push) ── s1          (y = 10 m)
    //   |                        |          footway links
    //   A ──────── street ────────── B      (y = 0 m)
    private final Node a = node(1, 0, 0);
    private final Node b = node(2, 0, 300);
    private final Node sidewalkStart = node(3, 10, 0);
    private final Node sidewalkEnd = node(4, 10, 300);
    private final Graph graph = Graph.builder()
            .addTwoWay(Edge.between(a, b).build())
            .addTwoWay(Edge.between(sidewalkStart, sidewalkEnd).wayType(WayType.FOOTWAY).build())
            .addTwoWay(Edge.between(a, sidewalkStart).wayType(WayType.FOOTWAY).build())
            .addTwoWay(Edge.between(b, sidewalkEnd).wayType(WayType.FOOTWAY).build())
            .build();
    private final Router router = new Router(graph);

    @Test
    void strictModeSnapsPastNodesItCannotRideFrom() {
        // The clicks are closest to the sidewalk nodes, which strict mode may not use.
        double fromLat = lat(9);
        double toLat = lat(9);

        assertEquals(sidewalkStart, router.snap(fromLat, lon(0), new CityProfile(true)).orElseThrow());
        assertEquals(a, router.snap(fromLat, lon(0), new CityProfile(false)).orElseThrow());

        Route strict = router.route(fromLat, lon(0), toLat, lon(300), new CityProfile(false)).orElseThrow();
        assertEquals(List.of(a, b), strict.nodes());
    }

    @Test
    void neverSnapsToASmallIslandCutOffFromTheMainNetwork() {
        // A 20 m path right next to the destination, reachable only over a road closed to bikes.
        Node islandA = node(10, 30, 300);
        Node islandB = node(11, 30, 320);
        Graph withIsland = Graph.builder()
                .addTwoWay(Edge.between(a, b).build())
                .addTwoWay(Edge.between(islandA, islandB).wayType(WayType.PATH).build())
                .addTwoWay(Edge.between(b, islandA).bikeAccess(BikeAccess.NO).build())
                .build();
        Router islandRouter = new Router(withIsland);

        assertEquals(b, islandRouter.snap(lat(29), lon(305), new CityProfile()).orElseThrow());
        Route route = islandRouter.route(lat(0), lon(0), lat(29), lon(305), new CityProfile()).orElseThrow();
        assertEquals(List.of(a, b), route.nodes());
    }

    @Test
    void obstaclesDoNotChangeTheCachedNetwork() {
        CityProfile city = new CityProfile();
        assertSame(router.areas(city), router.areas(city.avoiding(List.of())));
        assertSame(router.areas(city), router.areas(new CityProfile()));
    }

    @Test
    void routesThroughEveryPointInOrder() {
        // There and back: A → B → A, two legs meeting at B.
        Route route = router.routeVia(List.of(new double[] {lat(0), lon(0)}, new double[] {lat(0), lon(300)},
                new double[] {lat(0), lon(0)}), new CityProfile(false)).orElseThrow();

        assertEquals(List.of(a, b, a), route.nodes());
        assertEquals(2 * route.edges().getFirst().lengthM(), route.distanceM(), 1e-6);
    }

    @Test
    void aViaPointOnTheSidewalkMakesTheRoutePushThere() {
        // With pushing allowed the via point snaps to the sidewalk, so the route walks along it.
        CityProfile city = new CityProfile(true);
        Route route = router.routeVia(List.of(new double[] {lat(0), lon(0)}, new double[] {lat(10), lon(150)},
                new double[] {lat(0), lon(300)}), city).orElseThrow();

        assertTrue(route.nodes().contains(sidewalkStart) || route.nodes().contains(sidewalkEnd));
        assertTrue(route.longestStretchM(city::isPushing) > 0);
        assertEquals(0, route.longestStretchM(edge -> false));
    }

    @Test
    void noRouteWhenNothingIsRideable() {
        Graph onlyStairs = Graph.builder().addTwoWay(Edge.between(a, b).wayType(WayType.STEPS).build()).build();
        assertTrue(new Router(onlyStairs).route(lat(0), lon(0), lat(0), lon(300), new CityProfile()).isEmpty());
    }

    @Test
    void profilesAreCreatedByName() {
        assertInstanceOf(CityProfile.class, Profiles.create("City", true));
        assertEquals("mountain", Profiles.create("mountain", true).name());
        assertEquals("cargo", Profiles.create("cargo", false).name());
        assertThrows(IllegalArgumentException.class, () -> Profiles.create("tandem", true));
    }
}
