package cn.edu.buaa.soft.polypet.plugin.ui;

import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;

/**
 * 可缩放窗口的最大化与还原。JavaFX 会把透明舞台最大化到整个屏幕并盖住任务栏，因此改为铺满当前屏幕的工作区。
 * 还原位置存放在舞台自身的属性中，随舞台一同释放。
 */
final class WindowZoom {
    private WindowZoom() {}

    static boolean active(Stage stage) {
        return stage.isMaximized() || stage.getProperties().containsKey(WindowZoom.class);
    }

    static void toggle(Stage stage) {
        if (stage.isMaximized()) {
            stage.setMaximized(false);
        } else if (stage.getProperties().remove(WindowZoom.class) instanceof Rectangle2D previous) {
            place(stage, previous);
        } else {
            stage.getProperties().put(WindowZoom.class,
                    new Rectangle2D(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight()));
            place(stage, workArea(stage));
        }
    }

    private static Rectangle2D workArea(Stage stage) {
        double x = stage.getX() + stage.getWidth() / 2;
        double y = stage.getY() + stage.getHeight() / 2;
        var screens = Screen.getScreensForRectangle(x, y, 1, 1);
        return (screens.isEmpty() ? Screen.getPrimary() : screens.getFirst()).getVisualBounds();
    }

    private static void place(Stage stage, Rectangle2D bounds) {
        stage.setX(bounds.getMinX());
        stage.setY(bounds.getMinY());
        stage.setWidth(bounds.getWidth());
        stage.setHeight(bounds.getHeight());
    }
}
