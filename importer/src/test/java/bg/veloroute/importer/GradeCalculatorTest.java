package bg.veloroute.importer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GradeCalculatorTest {

    @Test
    void constantSlopeGivesConstantGrade() {
        double[] distance = {0, 50, 100, 150, 200};
        double[] elevation = {600, 602, 604, 606, 608};
        assertArrayEquals(new double[]{4, 4, 4, 4}, GradeCalculator.segmentGrades(distance, elevation, 60), 1e-9);
    }

    @Test
    void shortNoisySegmentIsSmoothedByTheWindow() {
        // A flat road with a 2 m DEM spike on a 5 m segment: raw grade would be 40 %.
        double[] distance = {0, 50, 55, 100};
        double[] elevation = {600, 600, 602, 600};
        double[] grades = GradeCalculator.segmentGrades(distance, elevation, 60);
        assertTrue(Math.abs(grades[1]) < 5, "spike segment: " + grades[1]);
    }

    @Test
    void wayShorterThanTheWindowUsesItsEnds() {
        double[] grades = GradeCalculator.segmentGrades(new double[]{0, 10, 20}, new double[]{600, 600.5, 601}, 60);
        assertArrayEquals(new double[]{5, 5}, grades, 1e-9);
    }

    @Test
    void unknownElevationGivesFlatGrade() {
        double[] grades = GradeCalculator.segmentGrades(new double[]{0, 100}, new double[]{Double.NaN, 610}, 60);
        assertEquals(0, grades[0]);
    }

    @Test
    void zeroLengthSegmentTakesTheSurroundingGrade() {
        // Duplicate node positions happen in OSM. The segment adds no climb (length 0) but must not be NaN.
        double[] grades = GradeCalculator.segmentGrades(new double[]{0, 0, 100}, new double[]{600, 600, 605}, 60);
        assertEquals(5, grades[0], 1e-9);
        assertEquals(5, grades[1], 1e-9);
    }

    @Test
    void interpolatesBetweenNodes() {
        double[] distance = {0, 100};
        double[] elevation = {600, 610};
        assertEquals(605, GradeCalculator.elevationAt(distance, elevation, 50), 1e-9);
        assertEquals(600, GradeCalculator.elevationAt(distance, elevation, -5), 1e-9);
        assertEquals(610, GradeCalculator.elevationAt(distance, elevation, 150), 1e-9);
    }
}
