package bg.veloroute.backend.graph;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;

/**
 * Where the road graph is read from.
 *
 * @param path          the {@code graph.bin} file written by the importer. In Docker and Kubernetes an
 *                      init container copies it from object storage (RustFS / S3) into a shared volume first.
 * @param loadOnStartup read the file once the application has started (off in tests that use
 *                      hand-built graphs)
 */
@Validated
@ConfigurationProperties("veloroute.graph")
public record GraphProperties(@NotNull Path path, @DefaultValue("true") boolean loadOnStartup) {
}
