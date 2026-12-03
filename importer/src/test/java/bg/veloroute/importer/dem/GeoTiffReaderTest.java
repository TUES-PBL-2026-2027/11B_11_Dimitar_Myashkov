package bg.veloroute.importer.dem;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeoTiffReaderTest {

    // Not multiples of the 16-pixel tile size, so edge tiles are padded.
    private static final int WIDTH = 37;
    private static final int HEIGHT = 21;

    private static float[] gradient() {
        float[] values = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                values[y * WIDTH + x] = 500.25f + y * 10 + x * 0.5f;
            }
        }
        return values;
    }

    static Stream<Arguments> variants() {
        List<Arguments> variants = new ArrayList<>();
        for (boolean tiled : List.of(true, false)) {
            for (boolean deflate : List.of(true, false)) {
                for (boolean predictor : List.of(true, false)) {
                    for (ByteOrder order : List.of(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
                        variants.add(Arguments.of(tiled, deflate, predictor, order));
                    }
                }
            }
        }
        return variants.stream();
    }

    @ParameterizedTest(name = "tiled={0} deflate={1} floatPredictor={2} {3}")
    @MethodSource("variants")
    void readsEveryCellInEverySupportedVariant(boolean tiled, boolean deflate, boolean predictor, ByteOrder order)
            throws IOException {
        float[] values = gradient();
        TestTiffWriter writer = new TestTiffWriter(WIDTH, HEIGHT, values)
                .deflate(deflate).floatPredictor(predictor).order(order);
        if (tiled) {
            writer.tiles(16);
        } else {
            writer.strips(5);
        }

        ElevationGrid grid = GeoTiffReader.read(writer.write());

        assertEquals(WIDTH, grid.width());
        assertEquals(HEIGHT, grid.height());
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                assertEquals(values[y * WIDTH + x], grid.valueAt(x, y), 0.0, "cell " + x + "," + y);
            }
        }
    }

    @Test
    void pixelIsAreaPutsCellCentresHalfACellIn() throws IOException {
        ElevationGrid grid = GeoTiffReader.read(new TestTiffWriter(WIDTH, HEIGHT, gradient())
                .origin(23.0, 43.0, 0.1).write());

        assertEquals(500.25, grid.elevationAt(42.95, 23.05), 1e-4);          // centre of the NW cell
        assertEquals(500.25 + 0.25, grid.elevationAt(42.95, 23.10), 1e-4);  // halfway to the next column
        assertEquals(500.25 + 10 + 0.5, grid.elevationAt(42.85, 23.15), 1e-4);
    }

    @Test
    void pixelIsPointPutsCellCentresOnTheTiepoint() throws IOException {
        ElevationGrid grid = GeoTiffReader.read(new TestTiffWriter(WIDTH, HEIGHT, gradient())
                .origin(23.0, 43.0, 0.1).pixelIsPoint(true).write());

        assertEquals(500.25, grid.elevationAt(43.0, 23.0), 1e-4);
        assertEquals(500.25 + 10, grid.elevationAt(42.9, 23.0), 1e-4);
    }

    @Test
    void pointsOutsideTheGridHaveNoElevation() throws IOException {
        ElevationGrid grid = GeoTiffReader.read(new TestTiffWriter(WIDTH, HEIGHT, gradient())
                .origin(23.0, 43.0, 0.1).write());

        assertTrue(Double.isNaN(grid.elevationAt(43.5, 23.5)));
        assertTrue(Double.isNaN(grid.elevationAt(42.5, 22.5)));
    }

    @Test
    void noDataCellsAreSkippedWhenInterpolating() throws IOException {
        float[] values = gradient();
        values[0] = -32767f;
        ElevationGrid grid = GeoTiffReader.read(new TestTiffWriter(WIDTH, HEIGHT, values)
                .origin(23.0, 43.0, 0.1).noData("-32767").write());

        assertTrue(Double.isNaN(grid.valueAt(0, 0)));
        // Halfway between the missing cell and its east neighbour: only the neighbour counts.
        assertEquals(500.75, grid.elevationAt(42.95, 23.10), 1e-4);
    }

    @Test
    void rejectsFilesItCannotRead() {
        assertThrows(IOException.class, () -> GeoTiffReader.read("not a tiff file".getBytes()));
        assertThrows(IOException.class, () -> GeoTiffReader.read(new byte[]{'I', 'I', 43, 0, 8, 0, 0, 0}));
    }
}
