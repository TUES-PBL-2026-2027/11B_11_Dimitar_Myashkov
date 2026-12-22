package bg.veloroute.backend.auth;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Signing of access tokens.
 *
 * @param secret   HMAC-SHA256 key, at least 32 characters; every API replica must use the same one
 *                 (environment variable {@code VELOROUTE_JWT_SECRET} in production)
 * @param lifetime how long a token is valid
 */
@Validated
@ConfigurationProperties("veloroute.jwt")
public record JwtProperties(@NotNull @Size(min = 32, message = "must be at least 32 characters") String secret,
                            @NotNull Duration lifetime) {
}
