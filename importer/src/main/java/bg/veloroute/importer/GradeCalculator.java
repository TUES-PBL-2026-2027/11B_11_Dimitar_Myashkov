package bg.veloroute.importer;

import java.util.Arrays;

/**
 * Grades along one way. A single 5 m segment between two noisy DEM samples can show a 30 %
 * "climb", so each segment's grade is measured over a window centred on it (clamped to the way).
 */
final class GradeCalculator {

    private GradeCalculator() {
    }

    /**
     * @param distance  cumulative distance of each node from the start of the way, in metres (non-decreasing)
     * @param elevation elevation of each node, {@code NaN} if unknown
     * @param windowM   length of the measuring window
     * @return grade in percent of each segment {@code i → i+1}; 0 where elevation is unknown
     */
    static double[] segmentGrades(double[] distance, double[] elevation, double windowM) {
        int n = distance.length;
        double total = distance[n - 1];
        double[] grades = new double[Math.max(0, n - 1)];
        for (int i = 0; i < n - 1; i++) {
            double from = distance[i];
            double to = distance[i + 1];
            double middle = (from + to) / 2;
            double low = Math.max(0, middle - windowM / 2);
            double high = Math.min(total, middle + windowM / 2);
            if (high - low < to - from) {
                low = from;
                high = to;
            }
            if (high - low <= 0) {
                continue; // zero-length segment
            }
            double grade = (elevationAt(distance, elevation, high) - elevationAt(distance, elevation, low))
                    / (high - low) * 100;
            grades[i] = Double.isFinite(grade) ? grade : 0;
        }
        return grades;
    }

    /** Elevation at a distance along the way, interpolated linearly between nodes. */
    static double elevationAt(double[] distance, double[] elevation, double at) {
        int index = Arrays.binarySearch(distance, at);
        if (index >= 0) {
            return elevation[index];
        }
        int after = -index - 1;
        if (after == 0) {
            return elevation[0];
        }
        if (after >= distance.length) {
            return elevation[distance.length - 1];
        }
        int before = after - 1;
        double t = (at - distance[before]) / (distance[after] - distance[before]);
        return elevation[before] + t * (elevation[after] - elevation[before]);
    }
}
