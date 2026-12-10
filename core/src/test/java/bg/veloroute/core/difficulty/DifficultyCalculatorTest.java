package bg.veloroute.core.difficulty;

import bg.veloroute.core.routing.RouteStats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DifficultyCalculatorTest {

    private final DifficultyCalculator calculator = new DifficultyCalculator();

    /** The worked examples from the project document, section 4. */
    @ParameterizedTest
    @CsvSource({
            // km, ascent m, max grade %, uneven, bike infra, expected score, difficulty
            "12, 150,  6, 0.1, 0.6, 16.3, EASY",
            "25, 300,  8, 0.2, 0.3, 34.7, MEDIUM",
            "35, 600, 12, 0.3, 0.2, 52.8, HARD",
    })
    void matchesTheProjectDocumentExamples(double km, double ascent, double grade, double uneven, double bike,
                                           double expectedScore, Difficulty expected) {
        RouteStats stats = new RouteStats(km * 1000, ascent, 0, grade, uneven, bike);
        double score = calculator.score(stats);

        assertEquals(expectedScore, score, 0.05); // the document rounds to one decimal (16.25 → 16.3)
        assertEquals(expected, calculator.classify(score));
    }

    @Test
    void thresholdsAreInclusiveFromBelow() {
        assertEquals(Difficulty.EASY, calculator.classify(19.999));
        assertEquals(Difficulty.MEDIUM, calculator.classify(20));
        assertEquals(Difficulty.MEDIUM, calculator.classify(44.999));
        assertEquals(Difficulty.HARD, calculator.classify(45));
    }

    @Test
    void customWeightsAreUsed() {
        DifficultyCalculator distanceOnly = new DifficultyCalculator(new DifficultyWeights(2, 0, 0, 0, 0, 10, 20));
        assertEquals(10, distanceOnly.score(new RouteStats(5000, 900, 0, 20, 1, 1)), 1e-9);
    }
}
