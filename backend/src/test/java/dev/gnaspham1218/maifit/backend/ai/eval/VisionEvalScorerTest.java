package dev.gnaspham1218.maifit.backend.ai.eval;

import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalScorer.Guess;
import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalScorer.Line;
import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalScorer.PhotoResult;
import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalScorer.Totals;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class VisionEvalScorerTest {

    private static VisionEvalLabel label(double grams, String... foods) {
        return new VisionEvalLabel("001.jpg", List.of(foods), grams, false);
    }

    @Test
    void errorIsTheSumOfErrorsOverTheTrueGrams() {
        PhotoResult result = VisionEvalScorer.score(List.of(label(320, "Gạo tẻ"), label(13, "Cá hồi")),
                List.of(new Guess("cơm trắng", "Gạo tẻ", 288), new Guess("cá hồi", "Cá hồi", 26)), Map.of());

        Totals totals = VisionEvalScorer.totals(result.lines());
        assertEquals(45.0 / 333, totals.error(), 1e-9);      // 13.5 %, not the 55 % average of 10 % and 100 %
        assertEquals(-19.0 / 333, totals.bias(), 1e-9);
        assertEquals(1.0, totals.foundRate());
    }

    @Test
    void aMissedFoodLowersTheFoundRateButHasNoGramError() {
        PhotoResult result = VisionEvalScorer.score(List.of(label(320, "Gạo tẻ"), label(50, "Trứng gà")),
                List.of(new Guess("cơm trắng", "Gạo tẻ", 320), new Guess("dầu ăn", "Dầu ăn", 5)), Map.of());

        assertNull(result.lines().get(1).guessGrams());
        assertEquals(0.5, VisionEvalScorer.totals(result.lines()).foundRate());
        assertEquals(0.0, VisionEvalScorer.totals(result.lines()).error());
        assertEquals("dầu ăn", result.extras().getFirst().aiName());
    }

    @Test
    void weightsWithBonesOnlyCountForTheName() {
        Line wing = new Line(new VisionEvalLabel("002.jpg", List.of("Cánh gà"), 77, true), 50.0);

        Totals totals = VisionEvalScorer.totals(List.of(wing));
        assertEquals(1, totals.found());
        assertEquals(0, totals.compared());
    }

    @Test
    void partsOfAMixAreAddedUp() {
        PhotoResult result = VisionEvalScorer.score(List.of(label(155, "Cà rốt", "Dưa chuột")),
                List.of(new Guess("cà rốt", "Cà rốt", 60), new Guess("dưa leo", "Dưa chuột", 80)), Map.of());

        assertEquals(140, result.lines().getFirst().guessGrams());
    }

    @Test
    void aFoodWeighedAloneAndInAMixBecomesOneTotal() {
        PhotoResult result = VisionEvalScorer.score(
                List.of(label(96, "Cà chua"), label(70, "Dọc mùng", "Cà chua")),
                List.of(new Guess("cà chua", "Cà chua", 120), new Guess("bạc hà", "Bạc hà", 40)),
                Map.of("Dọc mùng", Set.of("Bạc hà")));

        assertEquals(1, result.lines().size());
        assertEquals(166, result.lines().getFirst().label().grams());
        assertEquals(160, result.lines().getFirst().guessGrams());
    }

    @Test
    void theExactFoodWinsOverAnAcceptedLookAlike() {
        Map<String, Set<String>> accepted = Map.of("Cá nục", Set.of("Cá hồi"));
        PhotoResult result = VisionEvalScorer.score(List.of(label(80, "Cá nục"), label(13, "Cá hồi")),
                List.of(new Guess("cá hồi", "Cá hồi", 15)), accepted);

        assertFalse(result.lines().get(0).found());
        assertEquals(15, result.lines().get(1).guessGrams());
    }

    @Test
    void aFoodTheAppDoesNotHaveIsScoredByWhatTheModelWrote() {
        PhotoResult result = VisionEvalScorer.score(List.of(label(80, "Cá nục")),
                List.of(new Guess("Cá nục  chiên", "Cá chim", 70)), Map.of());

        assertEquals(70, result.lines().getFirst().guessGrams());
    }

    @Test
    void constantGuessIsTheScoreToBeat() {
        List<Line> rice = List.of(new Line(label(300, "Gạo tẻ"), 150.0), new Line(label(340, "Gạo tẻ"), 150.0));

        assertEquals(40.0 / 640, VisionEvalScorer.constantGuess(rice, 320).error(), 1e-9);
    }
}
