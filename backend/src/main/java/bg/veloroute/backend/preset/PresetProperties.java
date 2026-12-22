package bg.veloroute.backend.preset;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the preset routes are defined, and whether to bring the database in line with that file
 * whenever a road graph is loaded.
 *
 * @param source          a Spring resource location, e.g. {@code classpath:presets.json} or {@code file:/data/presets.json}
 * @param syncOnGraphLoad route every preset again and store it when a graph is put into service
 */
@ConfigurationProperties("veloroute.presets")
public record PresetProperties(@DefaultValue("classpath:presets.json") String source,
                               @DefaultValue("true") boolean syncOnGraphLoad) {
}
