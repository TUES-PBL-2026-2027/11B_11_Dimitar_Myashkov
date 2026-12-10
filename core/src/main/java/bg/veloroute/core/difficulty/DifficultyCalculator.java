package bg.veloroute.core.difficulty;

import bg.veloroute.core.routing.Route;
import bg.veloroute.core.routing.RouteStats;

import java.util.Objects;

/**
 * Rates how hard a route is:
 *
 * <pre>S = D + 1.5 × (H / 100) + 0.6 × G + 8 × P_uneven − 4 × P_bike</pre>
 *
 * with D in km, H the total ascent in m, G the max grade in %, and the P values shares from 0 to 1.
 * {@code S < 20} is easy, {@code 20 ≤ S < 45} medium, {@code S ≥ 45} hard.
 */
public final class DifficultyCalculator {

    private final DifficultyWeights weights;

    public DifficultyCalculator() {
        this(DifficultyWeights.DEFAULT);
    }

    public DifficultyCalculator(DifficultyWeights weights) {
        this.weights = Objects.requireNonNull(weights, "weights");
    }

    public double score(Route route) {
        return score(route.stats());
    }

    public double score(RouteStats stats) {
        return weights.perKm() * stats.distanceM() / 1000.0
                + weights.perHundredMetresClimb() * stats.ascentM() / 100.0
                + weights.perMaxGradePercent() * stats.maxGrade()
                + weights.perUnevenShare() * stats.unevenShare()
                + weights.perBikeInfraShare() * stats.bikeInfraShare();
    }

    public Difficulty classify(double score) {
        if (score >= weights.hardFrom()) {
            return Difficulty.HARD;
        }
        if (score >= weights.mediumFrom()) {
            return Difficulty.MEDIUM;
        }
        return Difficulty.EASY;
    }

    public Difficulty rate(Route route) {
        return classify(score(route));
    }
}
