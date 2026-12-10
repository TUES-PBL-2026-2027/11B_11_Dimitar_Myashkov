package bg.veloroute.backend;

import bg.veloroute.backend.graph.GraphService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The whole application over HTTP (MockMvc) with a real PostGIS database and the hand-built
 * {@link TestGraphs#grid()} as the road graph. Skipped when Docker is not available.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Import(PostgisContainer.class)
@TestPropertySource(properties = "veloroute.graph.load-on-startup=false")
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
}
