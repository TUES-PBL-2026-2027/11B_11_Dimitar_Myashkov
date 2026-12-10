package bg.veloroute.backend.preset;

import bg.veloroute.backend.routing.BikeType;
import bg.veloroute.backend.routing.LatLon;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PresetDefinitionTest {

    private static final List<String> TWO = List.of("42.68,23.31", "42.69, 23.32");

    @Test
    void cityByDefaultAndBlankTextsDropped() {
        PresetDefinition preset = new PresetDefinition("  Южен парк – Борисова градина ", " ", "", null, TWO);
        assertEquals("Южен парк – Борисова градина", preset.name());
        assertEquals(BikeType.CITY, preset.bike());
        assertNull(preset.description());
        assertNull(preset.area());
    }

    @Test
    void waypointsAreLatLonAsCopiedFromAMap() {
        PresetDefinition preset = new PresetDefinition("Бояна", null, "Витоша", "mountain", TWO);
        assertEquals(BikeType.MOUNTAIN, preset.bike());
        assertEquals(List.of(new LatLon(42.68, 23.31), new LatLon(42.69, 23.32)), preset.points());
    }

    @Test
    void rejectsWhatCannotBeAPreset() {
        assertThrows(IllegalArgumentException.class, () -> new PresetDefinition(" ", null, null, null, TWO));
        assertThrows(IllegalArgumentException.class,
                () -> new PresetDefinition("x".repeat(PresetDefinition.MAX_NAME + 1), null, null, null, TWO));
        assertThrows(IllegalArgumentException.class,
                () -> new PresetDefinition("One point", null, null, null, List.of("42.68,23.31")));
        assertThrows(IllegalArgumentException.class,
                () -> new PresetDefinition("Typo", null, null, null, List.of("42.68;23.31", "42.69,23.32")).points());
        assertThrows(IllegalArgumentException.class,
                () -> new PresetDefinition("Bike", null, null, "tandem", TWO).bike());
    }
}
