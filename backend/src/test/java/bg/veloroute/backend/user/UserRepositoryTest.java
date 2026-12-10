package bg.veloroute.backend.user;

import bg.veloroute.backend.PostgisContainer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The users table on a real PostGIS database, with the schema from the Flyway migrations. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgisContainer.class)
@Testcontainers(disabledWithoutDocker = true)
class UserRepositoryTest {

    @Autowired
    private UserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void migrationsCreateTheWholeSchema() {
        List<String> tables = jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY table_name""", String.class);
        assertTrue(tables.containsAll(List.of("users", "saved_routes", "preset_routes", "preset_route_waypoints",
                "route_ratings", "obstacles", "obstacle_confirmations")), tables.toString());
        assertEquals("POINT", jdbc.queryForObject(
                "SELECT type FROM geometry_columns WHERE f_table_name = 'obstacles'", String.class));
    }

    @Test
    void findsByEmailIgnoringCase() {
        User saved = users.saveAndFlush(new User("ivan", "Ivan@Example.org", "hash", Role.USER));
        assertEquals(saved.getId(), users.findByEmail("ivan@example.ORG").orElseThrow().getId());
        assertTrue(users.emailTaken("IVAN@example.org"));
        assertTrue(users.usernameTaken("IVAN"));
        assertFalse(users.usernameTaken("petar"));
        assertEquals(Role.USER, saved.getRole());
        assertTrue(saved.getCreatedAt() != null);
    }

    @Test
    void theDatabaseRejectsTheSameUsernameInOtherLetterCase() {
        users.saveAndFlush(new User("maria", "maria@example.org", "hash", Role.USER));
        assertThrows(DataIntegrityViolationException.class,
                () -> users.saveAndFlush(new User("Maria", "maria2@example.org", "hash", Role.USER)));
    }

    @Test
    void theDatabaseRejectsUnknownRoles() {
        assertThrows(org.springframework.dao.DataAccessException.class, () -> jdbc.update(
                "INSERT INTO users (username, email, password_hash, role) VALUES ('x_y', 'x@y.org', 'h', 'ADMIN')"));
    }
}
