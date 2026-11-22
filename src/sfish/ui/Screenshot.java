package sfish.ui;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

import javafx.scene.Scene;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;

/** 调试用：把 JavaFX Scene 渲染成 PNG（不依赖 javafx.swing）。 */
public final class Screenshot {

    private Screenshot() {
    }

    public static void save(Scene scene, String path, int x, int y, int w, int h) {
        try {
            WritableImage image = scene.snapshot(null);
            int iw = (int) image.getWidth();
            int ih = (int) image.getHeight();
            BufferedImage full = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
            PixelReader reader = image.getPixelReader();
            int[] row = new int[iw];
            for (int yy = 0; yy < ih; yy++) {
                reader.getPixels(0, yy, iw, 1, PixelFormat.getIntArgbInstance(), row, 0, iw);
                full.setRGB(0, yy, iw, 1, row, 0, iw);
            }
            int cx = Math.max(0, x);
            int cy = Math.max(0, y);
            int cw = Math.min(w, iw - cx);
            int ch = Math.min(h, ih - cy);
            BufferedImage out = full.getSubimage(cx, cy, cw, ch);
            File file = new File(path);
            File parent = file.getParentFile();
            if (parent != null)
                parent.mkdirs();
            ImageIO.write(out, "png", file);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
