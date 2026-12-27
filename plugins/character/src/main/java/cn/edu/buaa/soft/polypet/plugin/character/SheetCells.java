package cn.edu.buaa.soft.polypet.plugin.character;

import cn.edu.buaa.soft.polypet.api.service.character.Frame;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 把动作表里的格子换成 {@link Frame}。
 *
 * <p>普通格子共用整张精灵图，只记录视口，不复制像素。水平翻转的格子复制成一张单独的小图，
 * 同一格子只复制一次。这样角色包可以只画一个朝向，另一个朝向由数据声明。
 * 只在加载角色包的线程上使用，不需要同步。
 */
final class SheetCells {

    private final Image sheet;
    private final int cellWidth;
    private final int cellHeight;
    private final Map<PackManifest.Cell, Image> mirrored = new HashMap<>();

    SheetCells(Image sheet, int cellWidth, int cellHeight) {
        this.sheet = Objects.requireNonNull(sheet, "精灵图");
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
    }

    /**
     * 取得一个格子对应的帧。调用方应先用 {@link PackManifest#checkFits} 确认格子在图内。
     *
     * @throws IllegalStateException 需要翻转、但精灵图的像素无法读取
     */
    Frame frame(PackManifest.Cell cell, Duration duration) {
        if (!cell.mirror()) {
            Rectangle2D viewport = new Rectangle2D(
                    (double) cell.col() * cellWidth, (double) cell.row() * cellHeight, cellWidth, cellHeight);
            return new Frame(sheet, viewport, duration);
        }
        Image flipped = mirrored.computeIfAbsent(cell, this::mirror);
        return new Frame(flipped, new Rectangle2D(0, 0, cellWidth, cellHeight), duration);
    }

    private Image mirror(PackManifest.Cell cell) {
        PixelReader reader = sheet.getPixelReader();
        if (reader == null) {
            throw new IllegalStateException("精灵图的像素无法读取，不能翻转格子");
        }
        WritableImage copy = new WritableImage(cellWidth, cellHeight);
        PixelWriter writer = copy.getPixelWriter();
        int left = cell.col() * cellWidth;
        int top = cell.row() * cellHeight;
        for (int y = 0; y < cellHeight; y++) {
            for (int x = 0; x < cellWidth; x++) {
                writer.setArgb(cellWidth - 1 - x, y, reader.getArgb(left + x, top + y));
            }
        }
        return copy;
    }
}
