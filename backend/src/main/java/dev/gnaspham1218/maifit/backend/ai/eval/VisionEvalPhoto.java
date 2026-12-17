package dev.gnaspham1218.maifit.backend.ai.eval;

/**
 * One row of photos.csv.
 *
 * @param cropY square the size of the photo width starting at this row: what a user would frame in the app
 * @param mask  the scale display to paint black, null when its digits are not readable on this photo
 */
public record VisionEvalPhoto(String file, String split, boolean hasUtensil, int cropY, Box mask) {

    /** In pixels of the original photo. */
    public record Box(int x, int y, int width, int height) {}
}
