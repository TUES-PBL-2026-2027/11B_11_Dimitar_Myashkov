package bg.veloroute.backend.routing;

import bg.veloroute.backend.ApiTest;
import bg.veloroute.backend.TestGraphs;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RouteApiTest extends ApiTest {

    private static final String CORNER = TestGraphs.param(TestGraphs.point(0, 0));
    private static final String DIAGONAL = TestGraphs.param(TestGraphs.point(1, 1));

    @Test
    void routeIsAGeoJsonFeatureThatAvoidsTheStairs() throws Exception {
        mvc.perform(get("/api/route").param("from", CORNER).param("to", DIAGONAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("Feature"))
                .andExpect(jsonPath("$.geometry.type").value("LineString"))
                .andExpect(jsonPath("$.geometry.coordinates", hasSize(3))) // around the block, not up the stairs
                .andExpect(jsonPath("$.geometry.coordinates[0][0]").value(closeTo(TestGraphs.LON0, 1e-6)))
                .andExpect(jsonPath("$.properties.distanceM").value(closeTo(400, 1)))
                .andExpect(jsonPath("$.properties.profile").value("city"))
                .andExpect(jsonPath("$.properties.pushing").value(true))
                .andExpect(jsonPath("$.properties.pushingM").value(0.0))
                .andExpect(jsonPath("$.properties.difficulty").value("EASY"))
                .andExpect(jsonPath("$.properties.elevationProfile", hasSize(3)))
                .andExpect(jsonPath("$.properties.trip").doesNotExist());
    }

    @Test
    void otherProfilesAndStrictMode() throws Exception {
        mvc.perform(get("/api/route").param("from", CORNER).param("to", DIAGONAL)
                        .param("profile", "CARGO").param("pushing", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.properties.profile").value("cargo"))
                .andExpect(jsonPath("$.properties.pushing").value(false));
    }

    @Test
    void gpxDownload() throws Exception {
        mvc.perform(get("/api/route/gpx").param("from", CORNER).param("to", DIAGONAL))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/gpx+xml"))
                .andExpect(header().string("Content-Disposition", containsString("veloroute.gpx")))
                .andExpect(content().string(containsString("<trkpt")));
    }

    @Test
    void badInputIsAProblemDetail() throws Exception {
        mvc.perform(get("/api/route").param("from", "42.69").param("to", DIAGONAL))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("lat,lon")));
        mvc.perform(get("/api/route").param("from", CORNER).param("to", DIAGONAL).param("profile", "tandem"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/route").param("from", CORNER))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pointsOutsideSofiaAreRejected() throws Exception {
        mvc.perform(get("/api/route").param("from", CORNER).param("to", "42.1354,24.7453"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Outside the map"));
    }

    @Test
    void noRouteSuggestsPushingOnlyInStrictMode() throws Exception {
        String trap = TestGraphs.param(TestGraphs.trap());
        mvc.perform(get("/api/route").param("from", CORNER).param("to", trap).param("pushing", "false"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("No route"))
                .andExpect(jsonPath("$.hint").value(containsString("pushing=true")));
        mvc.perform(get("/api/route").param("from", CORNER).param("to", trap))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.hint").doesNotExist());
    }

    @Test
    void corsAllowsTheWebClient() throws Exception {
        mvc.perform(get("/api/route").param("from", CORNER).param("to", DIAGONAL)
                        .header("Origin", "http://localhost:5173"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(get("/api/route").param("from", CORNER).param("to", DIAGONAL)
                        .header("Origin", "https://evil.example"))
                .andExpect(status().isForbidden());
    }

    @Test
    void apiDescriptionAndHealthArePublic() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/route']").exists())
                .andExpect(jsonPath("$.paths['/api/trip']").exists());
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.graph.details.nodes").value(greaterThan(200)));
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    }
}
