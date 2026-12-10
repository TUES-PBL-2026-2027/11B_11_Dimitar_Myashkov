package bg.veloroute.core.profile;

import bg.veloroute.core.graph.Barrier;
import bg.veloroute.core.graph.BikeAccess;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.Surface;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.obstacle.Obstacle;
import bg.veloroute.core.obstacle.ObstacleStatus;
import bg.veloroute.core.obstacle.ObstacleType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static bg.veloroute.core.TestGeo.lat;
import static bg.veloroute.core.TestGeo.lon;
import static bg.veloroute.core.TestGeo.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BikeProfileTest {

    private static final Node A = node(1, 0, 0);
    private static final Node B = node(2, 0, 100);

    static Stream<BikeProfile> allProfiles() {
        return Stream.of(
                new CityProfile(), new CityProfile(false),
                new MountainProfile(), new MountainProfile(false),
                new CargoProfile(), new CargoProfile(false));
    }

    private static Edge.Builder edge() {
        return Edge.between(A, B).lengthM(100).grade(0);
    }

    @ParameterizedTest
    @MethodSource("allProfiles")
    void stairsMotorwaysAndClosedWaysAreNeverTraversable(BikeProfile profile) {
        // Even with the most bike-friendly tags otherwise.
        assertFalse(profile.isTraversable(edge().wayType(WayType.STEPS).bikeAccess(BikeAccess.DESIGNATED).build()));
        assertFalse(profile.isTraversable(edge().wayType(WayType.STEPS).inPark(true).build()));
        assertFalse(profile.isTraversable(edge().wayType(WayType.MOTORWAY).bikeLane(true).build()));
        assertFalse(profile.isTraversable(edge().wayType(WayType.CYCLEWAY).bikeAccess(BikeAccess.NO).build()));
    }

    @ParameterizedTest
    @MethodSource("allProfiles")
    void ordinaryStreetIsTraversable(BikeProfile profile) {
        assertTrue(profile.isTraversable(edge().build()));
    }

    @ParameterizedTest
    @MethodSource("allProfiles")
    void costIsNeverBelowTheHeuristicLowerBound(BikeProfile profile) {
        // Every combination of tags; A* is only optimal if this holds for all of them.
        double lowerBound = profile.minCostPerMetre() * 100;
        for (WayType wayType : WayType.values()) {
            for (Surface surface : Surface.values()) {
                for (BikeAccess access : BikeAccess.values()) {
                    for (Barrier barrier : Barrier.values()) {
                        for (boolean lane : List.of(false, true)) {
                            for (boolean park : List.of(false, true)) {
                                for (double grade : List.of(-12.0, 0.0, 6.0)) {
                                    Edge e = edge().wayType(wayType).surface(surface).bikeAccess(access)
                                            .barrier(barrier).bikeLane(lane).inPark(park).grade(grade).build();
                                    if (profile.isTraversable(e)) {
                                        assertTrue(profile.edgeCost(e) >= lowerBound - 1e-9,
                                                () -> profile + " cost below lower bound for " + e);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void cityCostsFollowTheInfrastructureOrder() {
        CityProfile city = new CityProfile();
        double cycleway = city.edgeCost(edge().wayType(WayType.CYCLEWAY).build());
        double parkPath = city.edgeCost(edge().wayType(WayType.FOOTWAY).inPark(true).build());
        double quiet = city.edgeCost(edge().wayType(WayType.RESIDENTIAL).build());
        double boulevard = city.edgeCost(edge().wayType(WayType.MAJOR_ROAD).build());
        double pushing = city.edgeCost(edge().wayType(WayType.FOOTWAY).build());

        assertEquals(70, cycleway, 1e-9);
        assertEquals(85, parkPath, 1e-9);
        assertEquals(100, quiet, 1e-9);
        assertEquals(160, boulevard, 1e-9);
        assertEquals(300, pushing, 1e-9);
    }

    @Test
    void boulevardWithBikeLaneCountsAsCycleway() {
        assertEquals(70, new CityProfile().edgeCost(edge().wayType(WayType.MAJOR_ROAD).bikeLane(true).build()), 1e-9);
    }

    @Test
    void cityPenalisesUnevenSurfaces() {
        CityProfile city = new CityProfile();
        assertEquals(130, city.edgeCost(edge().surface(Surface.SETT).build()), 1e-9);
        assertEquals(140, city.edgeCost(edge().surface(Surface.GRAVEL).build()), 1e-9);
        assertEquals(180, city.edgeCost(edge().surface(Surface.DIRT).build()), 1e-9);
    }

    @Test
    void climbingCostsMoreAndDescendingCostsNothingExtra() {
        CityProfile city = new CityProfile();
        assertEquals(100 * (1 + 0.15 * 6), city.edgeCost(edge().grade(6).build()), 1e-9);
        assertEquals(100, city.edgeCost(edge().grade(-6).build()), 1e-9);
    }

    @Test
    void strictModeForbidsPushing() {
        Edge sidewalk = edge().wayType(WayType.FOOTWAY).build();
        assertTrue(new CityProfile(true).isTraversable(sidewalk));
        assertFalse(new CityProfile(false).isTraversable(sidewalk));
    }

    @Test
    void footwayInParkOrWithBikeTagIsNotPushing() {
        CityProfile strict = new CityProfile(false);
        assertTrue(strict.isTraversable(edge().wayType(WayType.FOOTWAY).inPark(true).build()));
        assertTrue(strict.isTraversable(edge().wayType(WayType.FOOTWAY).bikeAccess(BikeAccess.YES).build()));
    }

    @Test
    void cargoCannotPassKerbsBarriersOrSand() {
        CargoProfile cargo = new CargoProfile();
        assertFalse(cargo.isTraversable(edge().barrier(Barrier.KERB).build()));
        assertFalse(cargo.isTraversable(edge().barrier(Barrier.CYCLE_BARRIER).build()));
        assertFalse(cargo.isTraversable(edge().surface(Surface.SAND).build()));
    }

    @Test
    void cityPassesKerbWithFixedPenalty() {
        CityProfile city = new CityProfile();
        Edge kerb = edge().barrier(Barrier.KERB).build();
        assertTrue(city.isTraversable(kerb));
        assertEquals(100 + BikeProfile.KERB_PENALTY_M, city.edgeCost(kerb), 1e-9);
    }

    @Test
    void mountainBikePrefersTracksAndGravelMoreThanCityBike() {
        Edge gravelTrack = edge().wayType(WayType.TRACK).surface(Surface.GRAVEL).build();
        assertTrue(new MountainProfile().edgeCost(gravelTrack) < new CityProfile().edgeCost(gravelTrack));
    }

    @Test
    void cargoSuffersMoreOnClimbs() {
        Edge climb = edge().grade(8).build();
        assertTrue(new CargoProfile().edgeCost(climb) > new CityProfile().edgeCost(climb));
    }

    @Test
    void activeObstacleClosesNearbyEdgesOnly() {
        Edge street = edge().build();
        Obstacle onStreet = new Obstacle(lat(5), lon(50), ObstacleType.CONSTRUCTION, ObstacleStatus.ACTIVE);
        Obstacle farAway = new Obstacle(lat(200), lon(50), ObstacleType.CONSTRUCTION, ObstacleStatus.ACTIVE);
        Obstacle pending = new Obstacle(lat(5), lon(50), ObstacleType.STAIRS, ObstacleStatus.PENDING);
        Obstacle resolved = new Obstacle(lat(5), lon(50), ObstacleType.STAIRS, ObstacleStatus.RESOLVED);

        CityProfile city = new CityProfile();
        assertFalse(city.avoiding(List.of(onStreet)).isTraversable(street));
        assertTrue(city.avoiding(List.of(farAway, pending, resolved)).isTraversable(street));
        assertEquals("city", city.avoiding(List.of(onStreet)).name());
    }
}
