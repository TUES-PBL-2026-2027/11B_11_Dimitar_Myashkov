package bg.veloroute.importer.osm;

import bg.veloroute.core.graph.Barrier;
import bg.veloroute.core.graph.BikeAccess;
import bg.veloroute.core.graph.Surface;
import bg.veloroute.core.graph.WayType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** One row per rule. Tags are written as {@code key=value;key=value}. */
class TagMapperTest {

    static Map<String, String> tags(String text) {
        Map<String, String> tags = new HashMap<>();
        if (text != null && !text.isBlank()) {
            for (String pair : text.split(";")) {
                String[] kv = pair.split("=", 2);
                tags.put(kv[0].trim(), kv[1].trim());
            }
        }
        return tags;
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", value = {
            "highway=cycleway,          CYCLEWAY",
            "highway=path,              PATH",
            "highway=bridleway,         PATH",
            "highway=footway,           FOOTWAY",
            "highway=pedestrian,        FOOTWAY",
            "highway=track,             TRACK",
            "highway=residential,       RESIDENTIAL",
            "highway=living_street,     RESIDENTIAL",
            "highway=service,           RESIDENTIAL",
            "highway=unclassified,      RESIDENTIAL",
            "highway=primary,           MAJOR_ROAD",
            "highway=secondary_link,    MAJOR_ROAD",
            "highway=tertiary,          MAJOR_ROAD",
            "highway=motorway,          MOTORWAY",
            "highway=trunk,             MOTORWAY",
            "highway=steps,             STEPS",
            "highway=construction,      NONE",
            "highway=platform,          NONE",
            "building=yes,              NONE",
    })
    void wayType(String tagText, WayType expected) {
        assertEquals(expected, TagMapper.wayType(tags(tagText)).orElse(null));
    }

    @ParameterizedTest
    @CsvSource({
            "highway=cycleway;bicycle=designated,        DESIGNATED",
            "highway=footway;bicycle=official,           DESIGNATED",
            "highway=footway;bicycle=yes,                YES",
            "highway=path;bicycle=permissive,            YES",
            "highway=footway;bicycle=no,                 NO",
            "highway=primary;bicycle=use_sidepath,       NO",
            "highway=service;access=private,             NO",
            "highway=service;access=no,                  NO",
            "highway=service;vehicle=no,                 NO",
            "highway=service;access=private;bicycle=yes, YES",
            "highway=footway;bicycle=dismount,           UNKNOWN",
            "highway=footway,                            UNKNOWN",
            "highway=residential;access=yes,             UNKNOWN",
    })
    void bikeAccess(String tagText, BikeAccess expected) {
        assertEquals(expected, TagMapper.bikeAccess(tags(tagText)));
    }

    @ParameterizedTest
    @CsvSource({
            "surface=asphalt,               PAVED",
            "surface=paving_stones,         PAVED",
            "surface=concrete,              PAVED",
            "surface=sett,                  SETT",
            "surface=cobblestone,           SETT",
            "surface=gravel,                GRAVEL",
            "surface=compacted,             GRAVEL",
            "surface=fine_gravel,           GRAVEL",
            "surface=dirt,                  DIRT",
            "surface=ground,                DIRT",
            "surface=grass,                 DIRT",
            "surface=sand,                  SAND",
            "surface=something_odd,         UNKNOWN",
            "highway=track;tracktype=grade1, PAVED",
            "highway=track;tracktype=grade2, GRAVEL",
            "highway=track;tracktype=grade4, DIRT",
            "surface=asphalt;tracktype=grade5, PAVED",
            "highway=residential,           UNKNOWN",
    })
    void surface(String tagText, Surface expected) {
        assertEquals(expected, TagMapper.surface(tags(tagText)));
    }

    @ParameterizedTest
    @CsvSource({
            "highway=primary;cycleway=lane,           true",
            "highway=primary;cycleway:right=track,    true",
            "highway=primary;cycleway:both=lane,      true",
            "highway=primary;cycleway=opposite_lane,  true",
            "highway=primary;cycleway=shared_lane,    false",
            "highway=primary;cycleway=no,             false",
            "highway=primary,                         false",
    })
    void bikeLane(String tagText, boolean expected) {
        assertEquals(expected, TagMapper.hasBikeLane(tags(tagText)));
    }

    @ParameterizedTest
    @CsvSource({
            "highway=residential,                              BOTH",
            "highway=residential;oneway=yes,                   FORWARD",
            "highway=residential;oneway=1,                     FORWARD",
            "highway=residential;oneway=-1,                    BACKWARD",
            "highway=residential;oneway=no,                    BOTH",
            "highway=residential;oneway=yes;oneway:bicycle=no, BOTH",
            "highway=residential;oneway=yes;cycleway=opposite, BOTH",
            "highway=residential;oneway=yes;cycleway:left=opposite_lane, BOTH",
            "highway=cycleway;oneway=yes,                      FORWARD",
            "highway=primary;junction=roundabout,              FORWARD",
            "highway=primary;junction=roundabout;oneway=no,    BOTH",
            "highway=residential;oneway=reversible,            BOTH",
    })
    void direction(String tagText, Direction expected) {
        assertEquals(expected, TagMapper.direction(tags(tagText)));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "EMPTY", value = {
            "barrier=cycle_barrier,          CYCLE_BARRIER",
            "barrier=kerb,                   KERB",
            "barrier=kerb;kerb=raised,       KERB",
            "barrier=kerb;kerb=lowered,      NONE",
            "barrier=kerb;kerb=flush,        NONE",
            "highway=crossing;kerb=raised,   KERB",
            "barrier=step,                   KERB",
            "barrier=bollard,                NONE",
            "barrier=gate,                   NONE",
            "EMPTY,                          NONE",
    })
    void barrier(String tagText, Barrier expected) {
        assertEquals(expected, TagMapper.barrier(tags(tagText)));
    }

    @ParameterizedTest
    @CsvSource({
            "bridge=yes,           true",
            "bridge=viaduct,       true",
            "tunnel=yes,           true",
            "tunnel=building_passage, true",
            "bridge=no,            false",
            "highway=residential,  false",
    })
    void bridgeOrTunnel(String tagText, boolean expected) {
        assertEquals(expected, TagMapper.isBridgeOrTunnel(tags(tagText)));
    }
}
