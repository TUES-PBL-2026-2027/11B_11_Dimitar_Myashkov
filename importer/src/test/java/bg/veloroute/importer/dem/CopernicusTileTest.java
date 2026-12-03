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
 * Checks the reader against the real Copernicus tile for Sofia. Skipped when the tile has not been
 * downloaded into {@code data/} (it is 41 MB and not in git).
 */
class CopernicusTileTest {

    private static final Path TILE = Path.of("..", "data", "Copernicus_DSM_COG_10_N42_00_E023_00_DEM.tif");

    private static ElevationGrid grid;

    @BeforeAll
    static void readTile() throws IOException {
        assumeTrue(Files.exists(TILE), "Copernicus tile not downloaded; skipping");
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
