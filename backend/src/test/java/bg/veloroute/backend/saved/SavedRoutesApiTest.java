package bg.veloroute.backend.saved;

import bg.veloroute.backend.ApiTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SavedRoutesApiTest extends ApiTest {

    private static final String LINE = "[[23.31, 42.68, 550.0], [23.3125, 42.68], [23.3125, 42.6818]]";

    private String ivan;
    private String maria;

    @BeforeEach
    void signUp() throws Exception {
        ivan = token();
        maria = token();
    }

    @Test
    void saveListGetAndDeleteAPlainRoute() throws Exception {
        String body = mvc.perform(post("/api/saved-routes").header("Authorization", "Bearer " + ivan)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(route("До работа", "city", LINE, null)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/saved-routes/")))
                .andExpect(jsonPath("$.name").value("До работа"))
                .andExpect(jsonPath("$.profile").value("city"))
                .andExpect(jsonPath("$.distanceM").value(420.0))
                .andExpect(jsonPath("$.trip").doesNotExist())
                .andExpect(jsonPath("$.geometry.coordinates", hasSize(3)))
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$.id");

        mvc.perform(get("/api/saved-routes").header("Authorization", "Bearer " + ivan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].geometry").doesNotExist());
        mvc.perform(get("/api/saved-routes/" + id).header("Authorization", "Bearer " + ivan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.geometry.type").value("LineString"))
                .andExpect(jsonPath("$.geometry.coordinates[0][0]").value(23.31));

        mvc.perform(delete("/api/saved-routes/" + id).header("Authorization", "Bearer " + ivan))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/saved-routes/" + id).header("Authorization", "Bearer " + ivan))
                .andExpect(status().isNotFound());
    }

    @Test
    void saveARoundTripWithItsStop() throws Exception {
        String trip = """
                {"mode": "ROUND_TRIP", "km": 6, "hills": "flat", "stop": [23.3125, 42.6818]}""";
        mvc.perform(post("/api/saved-routes").header("Authorization", "Bearer " + ivan)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(route("Магазин и обратно", "mountain", LINE, trip)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.trip.mode").value("ROUND_TRIP"))
                .andExpect(jsonPath("$.trip.km").value(6.0))
                .andExpect(jsonPath("$.trip.hills").value("flat"))
                .andExpect(jsonPath("$.trip.stop[1]").value(42.6818));
    }

    @Test
    void everyoneSeesOnlyTheirOwnRoutes() throws Exception {
        String body = mvc.perform(post("/api/saved-routes").header("Authorization", "Bearer " + ivan)
                        .contentType(MediaType.APPLICATION_JSON).content(route("Лично", "city", LINE, null)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$.id");

        mvc.perform(get("/api/saved-routes").header("Authorization", "Bearer " + maria))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/saved-routes/" + id).header("Authorization", "Bearer " + maria))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/saved-routes/" + id).header("Authorization", "Bearer " + maria))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/saved-routes/" + id).header("Authorization", "Bearer " + ivan))
                .andExpect(status().isOk());
    }

    @Test
    void invalidRoutesAreRejected() throws Exception {
        mvc.perform(post("/api/saved-routes").header("Authorization", "Bearer " + ivan)
                        .contentType(MediaType.APPLICATION_JSON).content(route("x", "city", "[[23.31, 42.68]]", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.coordinates").exists());
        mvc.perform(post("/api/saved-routes").header("Authorization", "Bearer " + ivan)
                        .contentType(MediaType.APPLICATION_JSON).content(route("x", "tandem", LINE, null)))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/saved-routes").header("Authorization", "Bearer " + ivan)
                        .contentType(MediaType.APPLICATION_JSON).content(route("x", "city", "[[23.31, 42.68], [200, 42.6]]", null)))
                .andExpect(status().isBadRequest());
        String loopWithStop = """
                {"mode": "LOOP", "km": 6, "hills": "flat", "stop": [23.3125, 42.6818]}""";
        mvc.perform(post("/api/saved-routes").header("Authorization", "Bearer " + ivan)
                        .contentType(MediaType.APPLICATION_JSON).content(route("x", "city", LINE, loopWithStop)))
                .andExpect(status().isBadRequest());
        String tooLong = """
                {"mode": "LOOP", "km": 500, "hills": "flat"}""";
        mvc.perform(post("/api/saved-routes").header("Authorization", "Bearer " + ivan)
                        .contentType(MediaType.APPLICATION_JSON).content(route("x", "city", LINE, tooLong)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlySignedInUsers() throws Exception {
        mvc.perform(get("/api/saved-routes")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/saved-routes").contentType(MediaType.APPLICATION_JSON).content(route("x", "city", LINE, null)))
                .andExpect(status().isUnauthorized());
    }

    private String token() throws Exception {
        String name = "u" + UUID.randomUUID().toString().substring(0, 8);
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "email": "%s@example.org", "password": "long-enough-password"}"""
                                .formatted(name, name)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private static String route(String name, String profile, String coordinates, String trip) {
        return """
                {"name": "%s", "profile": "%s", "pushing": true, "coordinates": %s,
                 "distanceM": 420, "ascentM": 2, "descentM": 0, "trip": %s}"""
                .formatted(name, profile, coordinates, trip == null ? "null" : trip);
    }
}
