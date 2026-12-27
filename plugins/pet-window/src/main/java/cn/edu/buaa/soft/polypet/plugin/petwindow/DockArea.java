package cn.edu.buaa.soft.polypet.plugin.petwindow;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/**
 * 桌宠窗口在一块屏幕区域里能去的范围，以"脚底中点"为基准点：左右不出界，脚底不低于区域底边，头顶不高于区域顶边。
 * 区域比桌宠还小时，基准点只能待在正中。
 *
 * <p>只做几何换算：窗口左上角与基准点互换，基准点与 {@link Placement} 的比例互换。不可变，不依赖 JavaFX 线程。
 */
final class DockArea {

    /** 离边缘不超过这么多像素就算贴边，换算成比例 0 或 1，分辨率变化后仍然贴边。 */
    static final double EDGE = 3;

    private final double minX;
    private final double maxX;
    private final double minY;
    private final double maxY;
    private final double pivotX;
    private final double pivotY;

    private DockArea(double minX, double maxX, double minY, double maxY, double pivotX, double pivotY) {
        this.minX = minX;
        this.maxX = maxX;
        this.minY = minY;
        this.maxY = maxY;
        this.pivotX = pivotX;
        this.pivotY = pivotY;
    }

    /**
     * @param area     可活动的屏幕区域
     * @param width    窗口宽度
     * @param baseline 窗口顶边到脚底的距离
     */
    static DockArea of(Rectangle2D area, double width, double baseline) {
        double pivotX = width / 2;
        double left = area.getMinX() + pivotX;
        double right = area.getMaxX() - pivotX;
        double top = area.getMinY() + baseline;
        double bottom = area.getMaxY();
        if (left > right) {
            left = (left + right) / 2;
            right = left;
        }
        if (top > bottom) {
            top = (top + bottom) / 2;
            bottom = top;
        }
        return new DockArea(left, right, top, bottom, pivotX, baseline);
    }

    /** 离窗口左上角 ({@code x}, {@code y}) 最近、且整只桌宠都在范围内的左上角。 */
    Point2D clamp(double x, double y) {
        return new Point2D(Math.clamp(x + pivotX, minX, maxX) - pivotX, Math.clamp(y + pivotY, minY, maxY) - pivotY);
    }

    /** 窗口左上角在 ({@code x}, {@code y}) 时的位置比例；先限制在范围内再换算。 */
    Placement placementOf(int screen, double x, double y) {
        return new Placement(screen, ratio(x + pivotX, minX, maxX), ratio(y + pivotY, minY, maxY));
    }

    /** 按位置比例摆放时窗口左上角的坐标。 */
    Point2D cornerOf(Placement placement) {
        return new Point2D(minX + placement.x() * (maxX - minX) - pivotX, minY + placement.y() * (maxY - minY) - pivotY);
    }

    private static double ratio(double value, double min, double max) {
        double inside = Math.clamp(value, min, max);
        if (max - inside <= EDGE) {
            return 1;
        }
        if (inside - min <= EDGE) {
            return 0;
        }
        return (inside - min) / (max - min);
    }
}
