package bg.veloroute.core.routing;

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouterTest {

    //   S ── sidewalk (push) ── s1          (y = 10 m)
    //   A ──────── street ────────── B      (y = 0 m)
    private final Node a = node(1, 0, 0);
    private final Node b = node(2, 0, 300);
    private final Node sidewalkStart = node(3, 10, 0);
    private final Node sidewalkEnd = node(4, 10, 300);
    private final Graph graph = Graph.builder()
            .addTwoWay(Edge.between(a, b).build())
            .addTwoWay(Edge.between(sidewalkStart, sidewalkEnd).wayType(WayType.FOOTWAY).build())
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
