package cn.edu.buaa.soft.polypet.plugin.windownotes;

import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** 只处理单帧 PNG。磁盘图片先检查字节数和尺寸，按预览分辨率抽样解码。 */
final class NoteImages {
    static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final int MAX_PIXELS = 16_000_000;
    private static final int MAX_SIDE = 8192;

    private NoteImages() {
    }

    static void validate(Image source) {
        if (source == null || source.isError() || source.getProgress() < 1 || source.getPixelReader() == null) {
            throw new IllegalArgumentException("截图无法读取，请重新复制");
        }
        checkSize((int) source.getWidth(), (int) source.getHeight());
    }

    static void checkSize(int width, int height) {
        if (width <= 0 || height <= 0 || width > MAX_SIDE || height > MAX_SIDE || (long) width * height > MAX_PIXELS) {
            throw new IllegalArgumentException("请将截图缩小到 1600 万像素以内，单边不超过 8192 像素");
        }
    }

    static void encode(Image source, Path file) throws IOException {
        validate(source);
        int width = (int) source.getWidth();
        int height = (int) source.getHeight();
        var raster = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) raster.getRaster().getDataBuffer()).getData();
        for (int y = 0; y < height; y += 64) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException();
            }
            source.getPixelReader().getPixels(0, y, width, Math.min(64, height - y),
                    PixelFormat.getIntArgbInstance(), pixels, y * width, width);
        }
        if (!ImageIO.write(raster, "png", file.toFile()) || Files.size(file) > MAX_BYTES) {
            throw new IOException("无法编码截图或截图超过 32 MiB");
        }
    }

    static Image preview(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_BYTES) {
            throw new IOException("截图缺失或过大");
        }
        var reader = ImageIO.getImageReadersByFormatName("png").next();
        try (var stream = Files.newInputStream(file);
             var input = new MemoryCacheImageInputStream(stream)) {
            reader.setInput(input, true, true);
            int w = reader.getWidth(0);
            int h = reader.getHeight(0);
            checkSize(w, h);
            int step = Math.max(1, (Math.max(w, h) + 1599) / 1600);
            var params = reader.getDefaultReadParam();
            params.setSourceSubsampling(step, step, 0, 0);
            var image = reader.read(0, params);
            int width = image.getWidth();
            int height = image.getHeight();
            int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
            var result = new WritableImage(width, height);
            result.getPixelWriter().setPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
            return result;
        } finally {
            reader.dispose();
        }
    }
}
