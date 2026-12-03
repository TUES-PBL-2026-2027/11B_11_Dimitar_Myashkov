package bg.veloroute.importer.park;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParkGeometryTest {

    @Test
    void squareContainsPointsInsideOnly() {
        Polygon square = new Polygon(new double[]{0, 0, 1, 1, 0}, new double[]{0, 1, 1, 0, 0});
        assertTrue(square.contains(0.5, 0.5));
        assertFalse(square.contains(1.5, 0.5));
        assertFalse(square.contains(0.5, -0.1));
    }

    @Test
    void concaveShapeExcludesTheNotch() {
        // An L shape: the top-right quarter of the 2×2 square is missing.
        Polygon l = new Polygon(new double[]{0, 0, 1, 1, 2, 2}, new double[]{0, 2, 2, 1, 1, 0});
        assertTrue(l.contains(0.5, 1.5));
        assertTrue(l.contains(1.5, 0.5));
        assertFalse(l.contains(1.5, 1.5));
    }

    @Test
    void parkAreasChecksEveryPark() {
        ParkAreas parks = new ParkAreas(List.of(
                new Polygon(new double[]{0, 0, 1, 1}, new double[]{0, 1, 1, 0}),
                new Polygon(new double[]{5, 5, 6, 6}, new double[]{5, 6, 6, 5})));
        assertTrue(parks.contains(5.5, 5.5));
        assertFalse(parks.contains(3, 3));
        assertEquals(2, parks.size());
    }

    @Test
    void joinsPiecesIntoARingWhicheverWayTheyPoint() {
        List<long[]> rings = RingAssembler.assemble(List.of(
                new long[]{1, 2, 3},
                new long[]{5, 4, 3},   // reversed
                new long[]{5, 6, 1}));
        assertEquals(1, rings.size());
        assertArrayEquals(new long[]{1, 2, 3, 4, 5, 6, 1}, rings.getFirst());
    }

    @Test
    void keepsClosedWaysAndDropsOpenRings() {
        List<long[]> rings = RingAssembler.assemble(List.of(
                new long[]{1, 2, 3, 1},
                new long[]{7, 8, 9}));  // never closes
        assertEquals(1, rings.size());
        assertArrayEquals(new long[]{1, 2, 3, 1}, rings.getFirst());
    }
}
