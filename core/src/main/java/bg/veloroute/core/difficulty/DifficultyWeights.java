package bg.veloroute.core.difficulty;

/**
 * Weights and thresholds of the difficulty score. All in one place so they can be calibrated
 * against how hard routes really feel.
 *
 * @param perKm                 points per kilometre
 * @param perHundredMetresClimb points per 100 m of ascent
 * @param perMaxGradePercent    points per percent of the steepest climb
 * @param perUnevenShare        points for a fully non-asphalt route (scaled by the share)
 * @param perBikeInfraShare     points for a route fully on bike infrastructure; negative makes it easier
 * @param mediumFrom            lowest score that counts as {@link Difficulty#MEDIUM}
 * @param hardFrom              lowest score that counts as {@link Difficulty#HARD}
 */
public record DifficultyWeights(double perKm,
                                double perHundredMetresClimb,
                                double perMaxGradePercent,
                                double perUnevenShare,
                                double perBikeInfraShare,
                                double mediumFrom,
                                double hardFrom) {

    /** Starting values from the project document. */
    public static final DifficultyWeights DEFAULT = new DifficultyWeights(1.0, 1.5, 0.6, 8.0, -4.0, 20, 45);

    public DifficultyWeights {
        if (mediumFrom >= hardFrom) {
            throw new IllegalArgumentException("mediumFrom must be below hardFrom");
        }
    }
}
