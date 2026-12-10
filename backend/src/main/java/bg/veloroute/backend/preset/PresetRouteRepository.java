package bg.veloroute.backend.preset;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PresetRouteRepository extends JpaRepository<PresetRoute, Long> {

    @EntityGraph(attributePaths = "waypoints")
    Optional<PresetRoute> findByName(String name);

    @EntityGraph(attributePaths = "waypoints")
    Optional<PresetRoute> findWithWaypointsById(long id);
}
