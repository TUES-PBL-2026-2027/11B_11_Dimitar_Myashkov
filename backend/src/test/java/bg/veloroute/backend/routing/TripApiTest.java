package bg.veloroute.backend.routing;

import bg.veloroute.backend.ApiTest;
import bg.veloroute.backend.TestGraphs;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TripApiTest extends ApiTest {

    private static final String CENTRE = TestGraphs.param(TestGraphs.point(7, 7));

    @Test
    void loopAlternativesAsAFeatureCollection() throws Exception {
        mvc.perform(get("/api/trip").param("from", CENTRE).param("km", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("FeatureCollection"))
                .andExpect(jsonPath("$.mode").value("LOOP"))
                .andExpect(jsonPath("$.hills").value("flat"))
                .andExpect(jsonPath("$.features.length()").value(lessThanOrEqualTo(3)))
                .andExpect(jsonPath("$.features[0].properties.trip.mode").value("LOOP"))
                .andExpect(jsonPath("$.features[0].properties.trip.targetM").value(4000.0))
                .andExpect(jsonPath("$.features[*].properties.distanceM", everyItem(greaterThan(3000.0))));
    }

    @Test
    void aToBAndRoundTrip() throws Exception {
        mvc.perform(get("/api/trip").param("from", CENTRE).param("to", TestGraphs.param(TestGraphs.point(9, 9)))
                        .param("km", "3").param("hills", "some"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("A_TO_B"))
                .andExpect(jsonPath("$.hills").value("some"));
        mvc.perform(get("/api/trip").param("from", CENTRE).param("stop", TestGraphs.param(TestGraphs.point(10, 7)))
                        .param("km", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("ROUND_TRIP"))
                .andExpect(jsonPath("$.features[0].properties.trip.viaPoints", hasSize(greaterThan(0))));
    }

    @Test
    void toAndStopTogetherIsABadRequest() throws Exception {
        String other = TestGraphs.param(TestGraphs.point(9, 9));
        mvc.perform(get("/api/trip").param("from", CENTRE).param("to", other).param("stop", other).param("km", "5"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/trip").param("from", CENTRE).param("km", "0"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/trip").param("from", CENTRE).param("km", "5").param("hills", "steep"))
                .andExpect(status().isBadRequest());
    }
}
