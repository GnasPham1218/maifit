package dev.gnaspham1218.maifit.backend.ai.eval;

import dev.gnaspham1218.maifit.backend.ai.eval.VisionEvalImages.Mode;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisionEvalImagesTest {

    private static final VisionEvalPhoto.Box DISPLAY = new VisionEvalPhoto.Box(400, 1400, 300, 100);

    private static byte[] whitePhoto() throws IOException {
        BufferedImage image = new BufferedImage(1080, 1920, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 1080, 1920);
        g.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", bytes);
        return bytes.toByteArray();
    }

    private static BufferedImage prepare(int cropY, Mode mode) throws IOException {
        VisionEvalPhoto info = new VisionEvalPhoto("001.jpg", "dev", true, cropY, DISPLAY);
        return ImageIO.read(new ByteArrayInputStream(VisionEvalImages.prepare(whitePhoto(), info, mode)));
    }

    private static int red(BufferedImage image, int x, int y) {
        return new Color(image.getRGB(x, y)).getRed();
    }

    @Test
    void theWholePhotoIsShrunkLikeInTheApp() throws IOException {
        BufferedImage full = prepare(500, Mode.FULL);

        assertEquals(576, full.getWidth());
        assertEquals(1024, full.getHeight());
        assertTrue(red(full, 293, 773) < 30, "the display is hidden");   // (550, 1450) * 0.533
        assertTrue(red(full, 293, 600) > 220, "the rest is kept");
    }

    @Test
    void theCropIsASquareAndMovesTheMaskWithIt() throws IOException {
        BufferedImage crop = prepare(500, Mode.CROP);

        assertEquals(1024, crop.getWidth());
        assertEquals(1024, crop.getHeight());
        assertTrue(red(crop, 521, 901) < 30, "the display is hidden");   // (550, 1450 - 500) * 0.948
        assertTrue(red(crop, 521, 700) > 220, "the rest is kept");
    }

    @Test
    void aCropOutsideThePhotoIsRejected() {
        assertThrows(IOException.class, () -> prepare(900, Mode.CROP));
    }
}
