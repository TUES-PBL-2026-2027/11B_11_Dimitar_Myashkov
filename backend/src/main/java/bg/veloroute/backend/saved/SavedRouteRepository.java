package bg.veloroute.backend.saved;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Saved routes, always looked up together with their owner (index {@code saved_routes_user_idx}). */
public interface SavedRouteRepository extends JpaRepository<SavedRoute, Long> {

    List<SavedRoute> findByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<SavedRoute> findByIdAndUserId(Long id, Long userId);
}
