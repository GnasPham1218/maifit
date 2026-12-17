package dev.gnaspham1218.maifit.backend.ai.eval;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Compares what the model said about one photo with the weighed foods. Pure functions, no Spring. */
public final class VisionEvalScorer {

    private VisionEvalScorer() {
    }

    /**
     * One food the model reported.
     *
     * @param tableName the foods row the app matched it to, null when the app found none
     */
    public record Guess(String aiName, String tableName, double grams) {}

    /** One weighed row and what the model said about it; guessGrams is null when the model missed the food. */
    public record Line(VisionEvalLabel label, Double guessGrams) {

        public boolean found() {
            return guessGrams != null;
        }

        /** Bones are on the scale but the model is told to leave them out: those grams cannot be compared. */
        public boolean gramsCount() {
            return found() && !label.includesBone();
        }
    }

    /** extras = reported foods that are in no label (a wrong name, or oil and onion nobody weighed). */
    public record PhotoResult(List<Line> lines, List<Guess> extras) {}

    /** Sums over many lines. error = sum of |guess - true| / sum of true, bias = the same with the sign kept. */
    public record Totals(int weighed, int found, int compared, double trueGrams, double guessGrams, double absoluteError) {

        public double foundRate() {
            return weighed == 0 ? Double.NaN : (double) found / weighed;
        }

        public double error() {
            return trueGrams == 0 ? Double.NaN : absoluteError / trueGrams;
        }

        public double bias() {
            return trueGrams == 0 ? Double.NaN : (guessGrams - trueGrams) / trueGrams;
        }
    }

    public static PhotoResult score(List<VisionEvalLabel> labels, List<Guess> guesses,
                                    Map<String, Set<String>> accepted) {
        List<VisionEvalLabel> merged = mergeOverlapping(labels);
        Double[] grams = new Double[merged.size()];
        List<Guess> left = new ArrayList<>(guesses);
        // The exact food first, so an accepted look-alike never takes the guess of a food that is really there
        claim(merged, grams, left, Map.of());
        claim(merged, grams, left, accepted);

        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < merged.size(); i++) lines.add(new Line(merged.get(i), grams[i]));
        return new PhotoResult(lines, left);
    }

    private static void claim(List<VisionEvalLabel> labels, Double[] grams, List<Guess> left,
                              Map<String, Set<String>> accepted) {
        // In the second pass a single food that already has its guess is closed; a mix still collects its parts
        boolean[] open = new boolean[labels.size()];
        for (int i = 0; i < open.length; i++) {
            open[i] = accepted.isEmpty() || grams[i] == null || labels.get(i).foods().size() > 1;
        }
        left.removeIf(guess -> {
            for (int i = 0; i < labels.size(); i++) {
                if (open[i] && labels.get(i).foods().stream().anyMatch(food -> isFood(guess, food, accepted))) {
                    grams[i] = (grams[i] == null ? 0 : grams[i]) + guess.grams();
                    return true;
                }
            }
            return false;
        });
    }

    private static boolean isFood(Guess guess, String food, Map<String, Set<String>> accepted) {
        if (sameName(guess, food)) return true;
        return accepted.getOrDefault(food, Set.of()).stream().anyMatch(name -> sameName(guess, name));
    }

    // "cá nục kho" is also "Cá nục". What the AI wrote counts too: the app may lack the food or match a close one.
    private static boolean sameName(Guess guess, String food) {
        String wanted = normalize(food);
        String said = normalize(guess.aiName());
        return (guess.tableName() != null && normalize(guess.tableName()).equals(wanted))
                || said.equals(wanted) || said.startsWith(wanted + " ");
    }

    static String normalize(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC).strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /**
     * "Cà chua" and "Dọc mùng + Cà chua" on one photo: the model gives one tomato figure for both, so they are
     * only comparable as one total.
     */
    static List<VisionEvalLabel> mergeOverlapping(List<VisionEvalLabel> labels) {
        List<VisionEvalLabel> merged = new ArrayList<>();
        for (VisionEvalLabel label : labels) {
            VisionEvalLabel current = label;
            for (int i = 0; i < merged.size(); ) {
                VisionEvalLabel other = merged.get(i);
                if (other.foods().stream().anyMatch(current.foods()::contains)) {
                    Set<String> foods = new LinkedHashSet<>(other.foods());
                    foods.addAll(current.foods());
                    current = new VisionEvalLabel(current.photo(), List.copyOf(foods),
                            other.grams() + current.grams(), other.includesBone() || current.includesBone());
                    merged.remove(i);
                } else {
                    i++;
                }
            }
            merged.add(current);
        }
        return merged;
    }

    public static Totals totals(Collection<Line> lines) {
        int found = 0;
        int compared = 0;
        double trueGrams = 0;
        double guessGrams = 0;
        double absolute = 0;
        for (Line line : lines) {
            if (line.found()) found++;
            if (!line.gramsCount()) continue;
            compared++;
            trueGrams += line.label().grams();
            guessGrams += line.guessGrams();
            absolute += Math.abs(line.guessGrams() - line.label().grams());
        }
        return new Totals(lines.size(), found, compared, trueGrams, guessGrams, absolute);
    }

    /** The same lines as if the model had always answered this many grams: the score to beat. */
    public static Totals constantGuess(Collection<Line> lines, double grams) {
        return totals(lines.stream().filter(Line::gramsCount).map(l -> new Line(l.label(), grams)).toList());
    }
}
