package bg.veloroute.importer.osm;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NodeStoreTest {

    @Test
    void storesManyNodesAndGrows() {
        NodeStore store = new NodeStore(16);
        Map<Long, double[]> expected = new HashMap<>();
        Random random = new Random(42);
        for (int i = 0; i < 200_000; i++) {
            long id = 1 + (random.nextLong() >>> 20); // large, sparse ids like real OSM
            double lat = 42.5 + random.nextDouble() * 0.3;
            double lon = 23.1 + random.nextDouble() * 0.4;
            store.put(id, lat, lon);
            expected.put(id, new double[]{lat, lon});
        }

        assertEquals(expected.size(), store.size());
        expected.forEach((id, coordinates) -> {
            assertTrue(store.contains(id));
            assertEquals(coordinates[0], store.lat(id), 1e-7);
            assertEquals(coordinates[1], store.lon(id), 1e-7);
        });
    }

    @Test
    void missingNodesHaveNoCoordinates() {
        NodeStore store = new NodeStore();
        store.put(7, 42.7, 23.3);
        assertFalse(store.contains(8));
        assertTrue(Double.isNaN(store.lat(8)));
    }

    @Test
    void puttingTheSameIdAgainReplacesIt() {
        NodeStore store = new NodeStore();
        store.put(7, 42.7, 23.3);
        store.put(7, 42.8, 23.4);
        assertEquals(1, store.size());
        assertEquals(42.8, store.lat(7), 1e-7);
    }

    @Test
    void rejectsNonPositiveIds() {
        assertThrows(IllegalArgumentException.class, () -> new NodeStore().put(0, 42.7, 23.3));
    }
}
