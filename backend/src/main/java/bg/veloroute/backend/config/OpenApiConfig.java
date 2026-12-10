package bg.veloroute.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The API description served at {@code /v3/api-docs} and {@code /swagger-ui.html}. */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI veloRouteOpenApi() {
        return new OpenAPI()
                .info(new Info().title("VeloRoute API")
                        .description("Bike routes in Sofia that never use stairs. Map data © OpenStreetMap "
                                + "contributors (ODbL); elevation FABDEM V1-2 (CC BY-NC-SA 4.0).")
                        .version("0.1.0")
                        .license(new License().name("Non-commercial school project")))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
