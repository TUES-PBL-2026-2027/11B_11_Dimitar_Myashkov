package bg.veloroute.backend.graph;

import bg.veloroute.backend.PostgisContainer;
import bg.veloroute.backend.TestGraphs;
import bg.veloroute.core.graph.GraphFile;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Startup with a graph file: the API is alive at once, ready (and routing) only once the file is
 * read. The file is created only after the context has started, so the first load attempt fails.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Import(PostgisContainer.class)
@Testcontainers(disabledWithoutDocker = true)
class GraphLoadingApiTest {

    private static final Path GRAPH_FILE = tempFile();

    @DynamicPropertySource
    static void graphPath(DynamicPropertyRegistry registry) {
        registry.add("veloroute.graph.path", GRAPH_FILE::toString);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private GraphService graphService;

    @Test
    void readyOnlyOnceTheGraphIsLoaded() throws Exception {
        awaitState(GraphService.State.FAILED); // the file did not exist at startup
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.components.graph.details.state").value("FAILED"));
        mvc.perform(get("/api/route").param("from", TestGraphs.param(TestGraphs.point(0, 0)))
                        .param("to", TestGraphs.param(TestGraphs.point(1, 1))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "10"))
                .andExpect(jsonPath("$.title").value("Road graph not loaded"));

        GraphFile.write(TestGraphs.grid(), GRAPH_FILE);
        graphService.load();

        assertEquals(GraphService.State.READY, graphService.state());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/api/route").param("from", TestGraphs.param(TestGraphs.point(0, 0)))
                        .param("to", TestGraphs.param(TestGraphs.point(1, 1))))
                .andExpect(status().isOk());
    }

    private void awaitState(GraphService.State wanted) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (graphService.state() != wanted && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(wanted, graphService.state());
    }

    private static Path tempFile() {
        try {
            Path dir = Files.createTempDirectory("veloroute-graph");
            dir.toFile().deleteOnExit();
            return dir.resolve("graph.bin");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
