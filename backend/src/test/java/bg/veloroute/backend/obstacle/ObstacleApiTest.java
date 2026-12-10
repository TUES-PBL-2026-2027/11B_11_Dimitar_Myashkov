package bg.veloroute.backend.obstacle;

import bg.veloroute.backend.ApiTest;
import bg.veloroute.backend.TestGraphs;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reports, votes and review over HTTP. The obstacles go on the test grid's row 10, which no other test
 * routes along, and every test leaves none of them ACTIVE, so other tests' routes are not affected.
 */
class ObstacleApiTest extends ApiTest {

    private static final String PASSWORD = "long-enough-password";

    @Autowired
    private JdbcClient jdbc;

    @Test
    void anActiveObstacleChangesTheRouteUntilItIsGone() throws Exception {
        String reporter = newUserToken();
        String ana = newUserToken();
        String boris = newUserToken();
        double[] spot = TestGraphs.point(10, 6);
        String from = TestGraphs.param(TestGraphs.point(10, 4));
        String to = TestGraphs.param(TestGraphs.point(10, 8));
        expectRouteLength(from, to, 4 * TestGraphs.BLOCK_M);

        long id = report(reporter, spot, "CONSTRUCTION", "Изкоп през цялото платно")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/obstacles/")))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.type").value("CONSTRUCTION"))
                .andExpect(jsonPath("$.lat", closeTo(spot[0], 1e-6)))
                .andExpect(jsonPath("$.reportedBy").doesNotExist())
                .andReturn().getResponse().getContentAsString().transform(body -> idOf(body));
        expectRouteLength(from, to, 4 * TestGraphs.BLOCK_M); // pending reports do not count

        vote(reporter, id, true).andExpect(status().isConflict());
        vote(ana, id, true).andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.stillThere").value(1));
        vote(boris, id, true).andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.stillThere").value(2));
        expectRouteLength(from, to, 6 * TestGraphs.BLOCK_M); // one block north and back around it

        mvc.perform(get("/api/obstacles").param("bbox", box(spot, 0.002)).param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem((int) id)));

        // Both who saw it change their minds: 0 still there, 2 gone.
        vote(ana, id, false).andExpect(jsonPath("$.status").value("ACTIVE"));
        vote(boris, id, false).andExpect(jsonPath("$.status").value("RESOLVED")).andExpect(jsonPath("$.gone").value(2));
        vote(ana, id, true).andExpect(status().isConflict());
        expectRouteLength(from, to, 4 * TestGraphs.BLOCK_M);
        mvc.perform(get("/api/obstacles").param("bbox", box(spot, 0.002)))
                .andExpect(jsonPath("$[*].id", not(hasItem((int) id))));
    }

    @Test
    void reportingNeedsAnAccountAPlaceOnTheMapAndPatience() throws Exception {
        double[] spot = TestGraphs.point(10, 12);
        mvc.perform(post("/api/obstacles").contentType(MediaType.APPLICATION_JSON)
                        .content(body(spot, "OTHER", null)))
                .andExpect(status().isUnauthorized());

        String token = newUserToken();
        report(token, new double[] {42.1354, 24.7453}, "OTHER", null).andExpect(status().isUnprocessableContent());
        report(token, spot, "TREE", null).andExpect(status().isBadRequest());
        report(token, spot, "OTHER", "x".repeat(ObstacleReport.MAX_DESCRIPTION + 1)).andExpect(status().isBadRequest());
        for (int i = 0; i < 5; i++) {
            report(token, spot, "HIGH_KERB", "Бордюр " + i).andExpect(status().isCreated());
        }
        report(token, spot, "HIGH_KERB", "Още един").andExpect(status().isTooManyRequests());
        report(newUserToken(), spot, "HIGH_KERB", null).andExpect(status().isCreated());
    }

    @Test
    void theMapListsReportsInsideTheBoxOnly() throws Exception {
        double[] spot = TestGraphs.point(10, 10);
        long id = idOf(report(newUserToken(), spot, "CLOSED_PATH", null).andReturn().getResponse().getContentAsString());

        mvc.perform(get("/api/obstacles").param("bbox", box(spot, 0.001)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem((int) id)));
        double[] far = TestGraphs.point(2, 2);
        mvc.perform(get("/api/obstacles").param("bbox", box(far, 0.001)))
                .andExpect(jsonPath("$[*].id", not(hasItem((int) id))));
        mvc.perform(get("/api/obstacles").param("bbox", box(spot, 0.001)).param("status", "ACTIVE"))
                .andExpect(jsonPath("$[*].id", not(hasItem((int) id))));
        mvc.perform(get("/api/obstacles/" + id)).andExpect(jsonPath("$.type").value("CLOSED_PATH"));

        mvc.perform(get("/api/obstacles").param("bbox", "23.4,42.6,23.3,42.7")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/obstacles").param("bbox", "23.3,42.6")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/obstacles").param("bbox", box(spot, 0.001)).param("status", "GONE"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/obstacles/999999")).andExpect(status().isNotFound());
    }

    @Test
    void moderatorsApproveRejectAndCloseReports() throws Exception {
        String user = newUserToken();
        String moderator = moderatorToken();
        double[] spot = TestGraphs.point(10, 13);
        long first = idOf(report(user, spot, "STAIRS", "Стъпала без рампа").andReturn().getResponse().getContentAsString());
        long second = idOf(report(user, spot, "OTHER", "Спам").andReturn().getResponse().getContentAsString());

        mvc.perform(get("/api/obstacles/queue").header("Authorization", "Bearer " + user)).andExpect(status().isForbidden());
        mvc.perform(get("/api/obstacles/queue").header("Authorization", "Bearer " + moderator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + first + ")].reportedBy").isNotEmpty());
        review(user, first, "ACTIVE").andExpect(status().isForbidden());
        review(moderator, first, "PENDING").andExpect(status().isBadRequest());

        review(moderator, first, "ACTIVE").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        review(moderator, second, "RESOLVED").andExpect(jsonPath("$.status").value("RESOLVED"));
        review(moderator, first, "RESOLVED").andExpect(jsonPath("$.status").value("RESOLVED"));
        mvc.perform(get("/api/obstacles/queue").header("Authorization", "Bearer " + moderator))
                .andExpect(jsonPath("$[*].id", not(hasItem((int) first))));

        Long reviewer = jdbc.sql("SELECT reviewed_by FROM obstacles WHERE id = :id").param("id", first)
                .query(Long.class).single();
        org.junit.jupiter.api.Assertions.assertNotNull(reviewer);
    }

    @Test
    void aModeratorWhoLostTheRoleIsRefusedDespiteTheOldToken() throws Exception {
        String name = "m" + UUID.randomUUID().toString().substring(0, 8);
        String token = moderatorToken(name);
        long id = idOf(report(newUserToken(), TestGraphs.point(10, 14), "OTHER", null)
                .andReturn().getResponse().getContentAsString());
        jdbc.sql("UPDATE users SET role = 'USER' WHERE username = :name").param("name", name).update();

        review(token, id, "ACTIVE").andExpect(status().isForbidden());
    }

    private void expectRouteLength(String from, String to, double metres) throws Exception {
        mvc.perform(get("/api/route").param("from", from).param("to", to))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.properties.distanceM", closeTo(metres, 5.0)));
    }

    private ResultActions report(String token, double[] spot, String type, String description) throws Exception {
        return mvc.perform(post("/api/obstacles").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body(spot, type, description)));
    }

    private ResultActions vote(String token, long id, boolean stillThere) throws Exception {
        return mvc.perform(post("/api/obstacles/" + id + "/confirm").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"stillThere\": " + stillThere + "}"));
    }

    private ResultActions review(String token, long id, String status) throws Exception {
        return mvc.perform(patch("/api/obstacles/" + id).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"" + status + "\"}"));
    }

    private String moderatorToken() throws Exception {
        return moderatorToken("m" + UUID.randomUUID().toString().substring(0, 8));
    }

    /** Signs up, is made a moderator in the database, then signs in again to get a token with the role. */
    private String moderatorToken(String name) throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(name, true)))
                .andExpect(status().isCreated());
        jdbc.sql("UPDATE users SET role = 'MODERATOR' WHERE username = :name").param("name", name).update();
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(name, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("MODERATOR"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private static String credentials(String name, boolean withUsername) {
        return withUsername
                ? "{\"username\": \"%s\", \"email\": \"%s@example.org\", \"password\": \"%s\"}".formatted(name, name, PASSWORD)
                : "{\"email\": \"%s@example.org\", \"password\": \"%s\"}".formatted(name, PASSWORD);
    }

    private static String body(double[] spot, String type, String description) {
        String text = description == null ? "null" : "\"" + description + "\"";
        return "{\"lat\": %s, \"lon\": %s, \"type\": \"%s\", \"description\": %s}"
                .formatted(spot[0], spot[1], type, text);
    }

    private static String box(double[] spot, double half) {
        return (spot[1] - half) + "," + (spot[0] - half) + "," + (spot[1] + half) + "," + (spot[0] + half);
    }

    private static long idOf(String body) {
        Number id = JsonPath.read(body, "$.id");
        return id.longValue();
    }
}
