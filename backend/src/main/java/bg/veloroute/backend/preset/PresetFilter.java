package bg.veloroute.backend.preset;

import bg.veloroute.backend.routing.LatLon;
import bg.veloroute.core.difficulty.Difficulty;

import java.util.Set;

/**
 * Filters of the catalogue; every one is optional.
 *
 * @param difficulties any of these (empty = all)
 * @param minKm        at least this long
 * @param maxKm        at most this long
 * @param near         only presets starting within {@code radiusKm} of this point, nearest first
 */
public record PresetFilter(Set<Difficulty> difficulties, Double minKm, Double maxKm, LatLon near, double radiusKm) {

    public static final double DEFAULT_RADIUS_KM = 10;
    public static final double MAX_RADIUS_KM = 50;

    public PresetFilter {
        difficulties = difficulties == null ? Set.of() : Set.copyOf(difficulties);
        if (minKm != null && !(minKm >= 0)) {
            throw new IllegalArgumentException("minKm must be 0 or more");
        }
        if (maxKm != null && !(maxKm > 0)) {
            throw new IllegalArgumentException("maxKm must be more than 0");
        }
        if (minKm != null && maxKm != null && minKm > maxKm) {
            throw new IllegalArgumentException("minKm is larger than maxKm");
        }
        if (!(radiusKm > 0 && radiusKm <= MAX_RADIUS_KM)) {
            throw new IllegalArgumentException("radiusKm must be more than 0 and at most " + MAX_RADIUS_KM);
        }
    }

    public static PresetFilter none() {
        return new PresetFilter(Set.of(), null, null, null, DEFAULT_RADIUS_KM);
    }
}
