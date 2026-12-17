package dev.gnaspham1218.maifit.backend.ai.eval;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Prepares a photo the way the browser does (frontend/src/utils/image.ts): optional square crop, longest side
 * at most 1024 px, JPEG quality 0.8. Also hides the scale display, or the model could read the answer.
 */
public final class VisionEvalImages {

    /** CROP = the square frame, FULL = "Gửi cả ảnh, không cắt". */
    public enum Mode { CROP, FULL }

    static final int MAX_SIDE = 1024;
    private static final float QUALITY = 0.8f;

    private VisionEvalImages() {
    }

    public static byte[] prepare(byte[] photo, VisionEvalPhoto info, Mode mode) throws IOException {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(photo));
        if (source == null) throw new IOException(info.file() + " is not a readable image");

        int width = source.getWidth();
        int height = source.getHeight();
        int cropY = 0;
        int cropHeight = height;
        if (mode == Mode.CROP) {
            if (info.cropY() < 0 || info.cropY() + width > height) {
                throw new IOException(info.file() + ": crop_y " + info.cropY() + " is outside the photo");
            }
            cropY = info.cropY();
            cropHeight = width;
        }

        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(width, cropHeight));
        int outWidth = (int) Math.round(width * scale);
        int outHeight = (int) Math.round(cropHeight * scale);
        BufferedImage out = new BufferedImage(outWidth, outHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(source, 0, 0, outWidth, outHeight, 0, cropY, width, cropY + cropHeight, null);
        if (info.mask() != null) {
            VisionEvalPhoto.Box box = info.mask();
            g.setColor(Color.BLACK);
            g.fillRect((int) Math.floor(box.x() * scale), (int) Math.floor((box.y() - cropY) * scale),
                    (int) Math.ceil(box.width() * scale) + 1, (int) Math.ceil(box.height() * scale) + 1);
        }
        g.dispose();
        return jpeg(out);
    }

    private static byte[] jpeg(BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var output = ImageIO.createImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(QUALITY);
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
