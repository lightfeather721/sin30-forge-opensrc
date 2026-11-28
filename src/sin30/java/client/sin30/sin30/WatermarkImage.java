package client.sin30.sin30;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

public final class WatermarkImage {
    public static final String TEXT = "sin30\u00b0";
    public static final String FONT_RESOURCE = "assets/sin30/fonts/GoogleSans.ttf";
    public static final int SCALE = 4;
    public static final int FONT_SIZE = 16;

    private WatermarkImage() {
    }

    public static Font loadFont() throws IOException, FontFormatException {
        InputStream resource = WatermarkImage.class.getResourceAsStream("/" + FONT_RESOURCE);
        if (resource == null) {
            String dir = System.getProperty("svc.resources");
            if (dir != null) resource = Files.newInputStream(Path.of(dir, FONT_RESOURCE));
        }
        if (resource == null) throw new IOException("Missing embedded Google Sans: " + FONT_RESOURCE);
        try (InputStream in = resource) {
            Font font = Font.createFont(Font.TRUETYPE_FONT, in);
            if (!font.getFamily(java.util.Locale.ROOT).equals("Google Sans")) {
                throw new FontFormatException("Expected Google Sans, found " + font.getFamily());
            }
            if (font.canDisplayUpTo(TEXT) != -1) {
                throw new FontFormatException("Google Sans is missing a watermark glyph");
            }
            return font.deriveFont(Font.PLAIN, (float) FONT_SIZE * SCALE);
        }
    }

    public static BufferedImage rasterize(Font font) {
        FontRenderContext context = new FontRenderContext(null, true, true);
        Rectangle2D bounds = font.getStringBounds(TEXT, context);
        int padding = SCALE;
        int width = (int) Math.ceil(bounds.getWidth()) + padding * 3;
        int height = (int) Math.ceil(bounds.getHeight()) + padding * 3;
        // Whole logical pixels keep the supersampled texture stable at every GUI scale.
        width = ((width + SCALE - 1) / SCALE) * SCALE;
        height = ((height + SCALE - 1) / SCALE) * SCALE;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                    RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            graphics.setFont(font);
            float baseline = padding - (float) bounds.getY();
            graphics.setColor(new Color(0, 0, 0, 180));
            graphics.drawString(TEXT, padding + SCALE, baseline + SCALE);
            graphics.setColor(Color.WHITE);
            graphics.drawString(TEXT, padding, baseline);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    public static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", bytes)) throw new IOException("PNG encoder unavailable");
        return bytes.toByteArray();
    }
}
