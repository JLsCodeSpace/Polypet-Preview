package cn.edu.buaa.soft.polypet.plugin.filestaging;

import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Path;

/** 在界面线程接收剪贴板的静态图像，后台读取像素并保存。 */
record ScreenshotPixels(Image source, int width, int height) {
    private static final int MAX_PIXELS = 36_000_000;
    private static final int STRIPE_ROWS = 64;

    static ScreenshotPixels capture(Image image) throws IOException {
        if (image == null || image.isError() || image.getProgress() < 1) {
            throw new IOException("剪贴板图片无法读取");
        }
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        if (width <= 0 || height <= 0) {
            throw new IOException("剪贴板图片尺寸无效");
        }
        if ((long) width * height > MAX_PIXELS) {
            throw new IOException("截图超过 3600 万像素，请缩小后重新粘贴");
        }
        return new ScreenshotPixels(image, width, height);
    }

    void writePng(Path file, StagingWork work) throws IOException {
        work.checkActive();
        PixelReader reader = source.getPixelReader();
        if (reader == null) {
            throw new IOException("剪贴板图片无法读取");
        }
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        for (int row = 0; row < height; row += STRIPE_ROWS) {
            work.checkActive();
            reader.getPixels(0, row, width, Math.min(STRIPE_ROWS, height - row), PixelFormat.getIntArgbInstance(),
                    pixels, row * width, width);
        }
        work.checkActive();
        if (!ImageIO.write(image, "png", file.toFile())) {
            throw new IOException("找不到 PNG 编码器");
        }
    }
}
