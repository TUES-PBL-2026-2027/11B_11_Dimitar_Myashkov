package bg.veloroute.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** The VeloRoute REST API. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class VeloRouteApplication {

    public static void main(String[] args) {
        SpringApplication.run(VeloRouteApplication.class, args);
    }
}
