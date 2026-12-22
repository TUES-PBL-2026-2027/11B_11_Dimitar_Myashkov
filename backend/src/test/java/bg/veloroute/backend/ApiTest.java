package bg.veloroute.backend;

import bg.veloroute.backend.graph.GraphService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole application over HTTP (MockMvc) with a real PostGIS database and the hand-built
 * {@link TestGraphs#grid()} as the road graph. Skipped when Docker is not available.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Import(PostgisContainer.class)
@TestPropertySource(properties = {"veloroute.graph.load-on-startup=false",
        "veloroute.presets.source=classpath:presets-test.json"})
@Testcontainers(disabledWithoutDocker = true)
public abstract class ApiTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected GraphService graphService;

    @BeforeEach
    void loadTestGraph() {
        if (graphService.network().isEmpty()) {
            graphService.use(TestGraphs.grid());
        }
    }

    /** Signs up a new user and returns their token. */
    protected String newUserToken() throws Exception {
        String name = "u" + UUID.randomUUID().toString().substring(0, 8);
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "email": "%s@example.org", "password": "long-enough-password"}"""
                                .formatted(name, name)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }
}
