package dev.gnaspham1218.maifit.backend.ai.eval;

import java.util.List;

/**
 * One row of labels.csv: what was really on the scale.
 *
 * @param foods one food, or several that were weighed together (only their total is known)
 */
public record VisionEvalLabel(String photo, List<String> foods, double grams, boolean includesBone) {

    public String title() {
        return String.join(" + ", foods);
    }
}
