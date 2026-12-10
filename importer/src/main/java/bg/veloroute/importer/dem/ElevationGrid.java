package bg.veloroute.importer.dem;

/**
 * A regular lat/lon grid of elevations, e.g. one Copernicus DEM tile. Row 0 is the northernmost row.
 * Values between grid points are interpolated bilinearly.
 */
public final class ElevationGrid implements ElevationModel {

    private final int width;
    private final int height;
    private final float[] values;
    private final double firstLat;
    private final double firstLon;
    private final double stepLat;
    private final double stepLon;

    /**
     * @param width    number of columns
     * @param height   number of rows
     * @param values   row-major values, {@code NaN} for no data
     * @param firstLat latitude of the centre of the north-west cell
     * @param firstLon longitude of the centre of the north-west cell
     * @param stepLat  distance between rows in degrees (positive; rows go south)
     * @param stepLon  distance between columns in degrees (positive; columns go east)
     */
    public ElevationGrid(int width, int height, float[] values,
                         double firstLat, double firstLon, double stepLat, double stepLon) {
        if (width <= 0 || height <= 0 || values.length != width * height) {
            throw new IllegalArgumentException("Grid size does not match the number of values");
        }
        if (stepLat <= 0 || stepLon <= 0) {
            throw new IllegalArgumentException("Grid steps must be positive");
        }
        this.width = width;
        this.height = height;
        this.values = values;
        this.firstLat = firstLat;
        this.firstLon = firstLon;
        this.stepLat = stepLat;
        this.stepLon = stepLon;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    /** The value of one cell, without interpolation. */
    public double valueAt(int column, int row) {
        return values[row * width + column];
    }

    @Override
    public double elevationAt(double lat, double lon) {
        double x = (lon - firstLon) / stepLon;
        double y = (firstLat - lat) / stepLat;
        // Points in the outer half-cell are clamped to the edge instead of being reported as missing.
        if (x < -0.5 || y < -0.5 || x > width - 0.5 || y > height - 0.5) {
            return Double.NaN;
        }
        x = Math.clamp(x, 0, width - 1);
        y = Math.clamp(y, 0, height - 1);

        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        int x1 = Math.min(x0 + 1, width - 1);
        int y1 = Math.min(y0 + 1, height - 1);
        double fx = x - x0;
        double fy = y - y0;

        // Weighted average of the four surrounding cells, skipping cells without data.
        double sum = 0;
        double weights = 0;
        double[][] corners = {
                {valueAt(x0, y0), (1 - fx) * (1 - fy)},
                {valueAt(x1, y0), fx * (1 - fy)},
                {valueAt(x0, y1), (1 - fx) * fy},
                {valueAt(x1, y1), fx * fy},
        };
        for (double[] corner : corners) {
            if (!Double.isNaN(corner[0]) && corner[1] > 0) {
                sum += corner[0] * corner[1];
                weights += corner[1];
            }
        }
        return weights > 0 ? sum / weights : Double.NaN;
    }
}
