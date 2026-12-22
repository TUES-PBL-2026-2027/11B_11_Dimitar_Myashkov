package bg.veloroute.backend;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A real PostgreSQL 16 + PostGIS database in Docker for tests (no H2 stand-in). Spring starts it
 * with the test context and points the datasource at it; Flyway then applies the migrations.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgisContainer {

    public static final DockerImageName IMAGE =
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres");

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgis() {
        return new PostgreSQLContainer(IMAGE);
    }
}
