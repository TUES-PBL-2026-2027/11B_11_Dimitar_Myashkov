package bg.veloroute.backend.preset;

import bg.veloroute.backend.ApiTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThan;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The catalogue over HTTP; the presets come from {@code presets-test.json}, routed on the test grid. */
class PresetApiTest extends ApiTest {

    @Autowired
    private PresetSync sync;

    @Autowired
    private DataSource dataSource;

    @Test
    void listsTheRoutablePresetsEasiestFirst() throws Exception {
        mvc.perform(get("/api/presets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", contains("Grid short", "Grid climb")))
                .andExpect(jsonPath("$[0].description").value("Five blocks east along the first street."))
                .andExpect(jsonPath("$[0].area").value("Test grid"))
                .andExpect(jsonPath("$[0].profile").value("city"))
                .andExpect(jsonPath("$[0].distanceM", closeTo(1000.0, 5.0)))
                .andExpect(jsonPath("$[0].difficulty").value("EASY"))
                .andExpect(jsonPath("$[0].start[0]", closeTo(23.31, 1e-6)))
                .andExpect(jsonPath("$[0].start[1]", closeTo(42.68, 1e-6)))
                .andExpect(jsonPath("$[0].fromYouM").doesNotExist())
                .andExpect(jsonPath("$[1].profile").value("mountain"))
                .andExpect(jsonPath("$[1].distanceM", closeTo(8400.0, 5.0)))
                .andExpect(jsonPath("$[1].ascentM", greaterThan(10.0)));
    }

    @Test
    void filtersByDifficultyLengthAndDistanceFromAPoint() throws Exception {
        expectNames("/api/presets?maxKm=2", "Grid short");
        expectNames("/api/presets?minKm=2", "Grid climb");
        expectNames("/api/presets?difficulty=HARD");
        expectNames("/api/presets?difficulty=easy,medium", "Grid short", "Grid climb");
        expectNames("/api/presets?difficulty=EASY&difficulty=MEDIUM&minKm=0.5&maxKm=10", "Grid short", "Grid climb");
        // Both start at the grid's south-west corner; its north-east corner is about 3.9 km away.
        expectNames("/api/presets?near=42.70518,23.34426&radiusKm=1");
        expectNames("/api/presets?near=42.70518,23.34426&radiusKm=5", "Grid climb", "Grid short");
        mvc.perform(get("/api/presets?near=42.6801,23.31"))
                .andExpect(jsonPath("$[0].fromYouM", lessThan(20.0)));

        mvc.perform(get("/api/presets?difficulty=EXTREME")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/presets?radiusKm=500&near=42.68,23.31")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/presets?minKm=5&maxKm=1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/presets?near=42.68")).andExpect(status().isBadRequest());
    }

    @Test
    void theDetailIsARouteFeatureWithElevationAndThePreset() throws Exception {
        long id = idOf("Grid climb");
        mvc.perform(get("/api/presets/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("Feature"))
                .andExpect(jsonPath("$.geometry.type").value("LineString"))
                .andExpect(jsonPath("$.geometry.coordinates[0]", hasSize(3)))
                .andExpect(jsonPath("$.properties.profile").value("mountain"))
                .andExpect(jsonPath("$.properties.distanceM", closeTo(8400.0, 5.0)))
                .andExpect(jsonPath("$.properties.elevationProfile", hasSize(greaterThan(10))))
                .andExpect(jsonPath("$.properties.difficulty").value("EASY"))
                .andExpect(jsonPath("$.properties.preset.id").value(id))
                .andExpect(jsonPath("$.properties.preset.name").value("Grid climb"))
                .andExpect(jsonPath("$.properties.preset.waypoints", hasSize(3)))
                .andExpect(jsonPath("$.properties.preset.waypoints[1][1]", closeTo(42.70518, 1e-6)));

        mvc.perform(get("/api/presets/999999")).andExpect(status().isNotFound());
    }

    @Test
    void ratingsAreAddedReplacedListedAndTakenBack() throws Exception {
        long id = idOf("Grid short");
        String ana = newUserToken();
        String boris = newUserToken();

        mvc.perform(put("/api/presets/" + id + "/rating").contentType(MediaType.APPLICATION_JSON)
                .content("{\"stars\": 4}")).andExpect(status().isUnauthorized());
        rate(ana, id, "{\"stars\": 6}").andExpect(status().isBadRequest());
        rate(ana, 999999, "{\"stars\": 3}").andExpect(status().isNotFound());

        rate(ana, id, "{\"stars\": 4, \"comment\": \"  Приятно, но с много светофари  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stars").value(4))
                .andExpect(jsonPath("$.comment").value("Приятно, но с много светофари"));
        rate(ana, id, "{\"stars\": 2, \"comment\": \" \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stars").value(2))
                .andExpect(jsonPath("$.comment").doesNotExist());
        rate(boris, id, "{\"stars\": 5, \"comment\": \"Супер\"}").andExpect(status().isOk());

        mvc.perform(get("/api/presets/" + id + "/ratings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averageStars").value(3.5))
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.ratings[0].comment").value("Супер"))
                .andExpect(jsonPath("$.ratings[1].stars").value(2));
        mvc.perform(get("/api/presets?maxKm=2"))
                .andExpect(jsonPath("$[0].averageStars").value(3.5))
                .andExpect(jsonPath("$[0].ratings").value(2));
        mvc.perform(get("/api/presets/" + id))
                .andExpect(jsonPath("$.properties.preset.averageStars").value(3.5));

        for (String token : List.of(ana, boris)) {
            mvc.perform(delete("/api/presets/" + id + "/rating").header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/presets/" + id + "/ratings"))
                .andExpect(jsonPath("$.count").value(0))
                .andExpect(jsonPath("$.averageStars").doesNotExist());
    }

    @Test
    void syncingAgainUpdatesInPlaceAndReportsWhatFailed() throws Exception {
        long before = idOf("Grid short");

        PresetSync.Report report = sync.sync(graphService.require());

        assertFalse(report.skipped());
        assertEquals(2, report.stored());
        assertEquals(1, report.failed().size());
        assertTrue(report.failed().getFirst().startsWith("Grid broken: waypoint 42.9,23.6 is outside the map"));
        assertEquals(List.of(), report.notInFile());
        assertEquals(before, idOf("Grid short"));
    }

    @Test
    void anotherInstanceHoldingTheLockMakesTheSyncSkip() throws Exception {
        try (Connection other = dataSource.getConnection(); Statement sql = other.createStatement()) {
            sql.execute("SELECT pg_advisory_lock(" + PresetSync.LOCK_KEY + ")");
            try {
                assertTrue(sync.sync(graphService.require()).skipped());
            } finally {
                sql.execute("SELECT pg_advisory_unlock(" + PresetSync.LOCK_KEY + ")");
            }
        }
        assertFalse(sync.sync(graphService.require()).skipped());
    }

    private org.springframework.test.web.servlet.ResultActions rate(String token, long id, String body)
            throws Exception {
        return mvc.perform(put("/api/presets/" + id + "/rating").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void expectNames(String url, String... names) throws Exception {
        mvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(names.length)));
        if (names.length > 0) {
            mvc.perform(get(url)).andExpect(jsonPath("$[*].name", contains(names)));
        }
    }

    private long idOf(String name) throws Exception {
        String body = mvc.perform(get("/api/presets")).andReturn().getResponse().getContentAsString();
        List<Integer> ids = JsonPath.read(body, "$[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }
}
