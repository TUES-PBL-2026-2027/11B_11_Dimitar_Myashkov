package bg.veloroute.backend.auth;

import bg.veloroute.backend.user.Role;
import bg.veloroute.backend.user.User;
import bg.veloroute.backend.user.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sign-up and sign-in. New accounts are always {@link Role#USER}; moderators are made in the database. */
@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    /** Compared against when the e-mail is unknown, so both cases take as long (no account probing). */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, TokenService tokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.dummyHash = passwordEncoder.encode("not-a-real-password");
    }

    @Transactional
    public AuthDtos.TokenResponse register(AuthDtos.RegisterRequest request) {
        String username = request.username().trim();
        String email = request.email().trim();
        if (users.usernameTaken(username)) {
            throw new UsernameTakenException(username);
        }
        if (users.emailTaken(email)) {
            throw new EmailTakenException();
        }
        User user;
        try {
            user = users.saveAndFlush(new User(username, email, passwordEncoder.encode(request.password()), Role.USER));
        } catch (DataIntegrityViolationException e) {
            // Two sign-ups with the same name at the same moment: the unique index decides.
            throw new UsernameTakenException(username);
        }
        return tokens.issue(user);
    }

    @Transactional(readOnly = true)
    public AuthDtos.TokenResponse login(AuthDtos.LoginRequest request) {
        var user = users.findByEmail(request.email().trim());
        String hash = user.map(User::getPasswordHash).orElse(dummyHash);
        boolean matches = passwordEncoder.matches(request.password(), hash);
        if (user.isEmpty() || !matches) {
            throw new InvalidLoginException();
        }
        return tokens.issue(user.get());
    }

    @Transactional(readOnly = true)
    public AuthDtos.UserView me(long userId) {
        return users.findById(userId).map(AuthDtos.UserView::of).orElseThrow(InvalidLoginException::new);
    }
}
