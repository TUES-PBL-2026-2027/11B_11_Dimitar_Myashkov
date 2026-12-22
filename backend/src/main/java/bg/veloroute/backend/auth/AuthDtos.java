package bg.veloroute.backend.auth;

import bg.veloroute.backend.user.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** Request and response bodies of {@code /api/auth}. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_.-]{3,32}",
                    message = "3–32 letters, digits, '_', '.' or '-'") String username,
            @NotBlank @Email @Size(max = 254) String email,
            // BCrypt uses only the first 72 bytes of a password.
            @NotBlank @Size(min = 8, max = 72, message = "8–72 characters") String password) {
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
    }

    public record UserView(long id, String username, String email, String role) {

        public static UserView of(User user) {
            return new UserView(user.getId(), user.getUsername(), user.getEmail(), user.getRole().name());
        }
    }

    /** A signed JWT to send as {@code Authorization: Bearer <token>}. */
    public record TokenResponse(String token, String tokenType, Instant expiresAt, UserView user) {

        public TokenResponse(String token, Instant expiresAt, UserView user) {
            this(token, "Bearer", expiresAt, user);
        }
    }
}
