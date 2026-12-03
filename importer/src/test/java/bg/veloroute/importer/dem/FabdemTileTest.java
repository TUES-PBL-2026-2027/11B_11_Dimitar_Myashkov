package bg.veloroute.importer.dem;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks the reader against the real FABDEM tile for Sofia (DEFLATE with horizontal predictor).
 * Skipped when the tile has not been downloaded into {@code data/} (it is 27 MB and not in git).
 */
class FabdemTileTest {

    private static final Path TILE = Path.of("..", "data", "N42E023_FABDEM_V1-2.tif");

    private static ElevationGrid grid;

    @BeforeAll
    static void readTile() throws IOException {
        assumeTrue(Files.exists(TILE), "FABDEM tile not downloaded; skipping");
        grid = GeoTiffReader.read(TILE);
    }

    @Test
    void tileCoversOneDegree() {
        assertEquals(3600, grid.width());
        assertEquals(3600, grid.height());
        assertTrue(Double.isNaN(grid.elevationAt(43.5, 23.5)), "north of the tile");
        assertTrue(Double.isNaN(grid.elevationAt(42.5, 24.5)), "east of the tile");
    }

    @Test
    void cherniVrahIsAbout2290Metres() {
        // Черни връх, the summit of Vitosha.
        assertEquals(2290, grid.elevationAt(42.5636, 23.2783), 20);
    }

    @Test
    void centralSofiaIsBetween500And650Metres() {
        double southPark = grid.elevationAt(42.6680, 23.3060); // Южен парк
        assertTrue(southPark > 500 && southPark < 650, "Южен парк: " + southPark);
    }
}
