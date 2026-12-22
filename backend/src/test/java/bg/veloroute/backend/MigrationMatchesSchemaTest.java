package bg.veloroute.backend;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The first migration is the schema designed and documented in docs/ (database.md, schema.sql). */
class MigrationMatchesSchemaTest {

    @Test
    void v1IsTheDocumentedSchema() throws IOException {
        String documented = Files.readString(Path.of("..", "docs", "schema.sql"));
        String migration = Files.readString(Path.of("src", "main", "resources", "db", "migration", "V1__init.sql"));
        assertEquals(documented, migration,
                "V1__init.sql differs from docs/schema.sql; applied migrations never change, so "
                        + "a schema change is a new V2__... migration plus an update of docs/");
    }
}
