package cn.edu.buaa.soft.polypet.plugin.ui;

import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Dialog;
import javafx.scene.input.MouseButton;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;

/** 透明圆角窗口和拖动行为。只在 JavaFX 线程装配，随场景一同释放。 */
public final class WindowFrame {
    private WindowFrame() {}

    /** 首次显示前调用。调用方先设置可调整大小标志和最小尺寸。 */
    public static void install(Stage stage, Scene scene) {
        stage.initStyle(StageStyle.TRANSPARENT);
        scene.setFill(Color.TRANSPARENT);
        scene.getRoot().getStyleClass().add("polypet-window");
        scene.getStylesheets().add(stylesheet());
        stage.setScene(scene);
        if (stage.isResizable()) WindowResize.install(stage);
    }

    /** 保留 JavaFX 对话框的所有者、模态范围、取消键和结果转换。 */
    public static void install(Dialog<?> dialog, String title, String icon) {
        dialog.initStyle(StageStyle.TRANSPARENT);
        var pane = dialog.getDialogPane();
        pane.getScene().setFill(Color.TRANSPARENT);
        pane.getStyleClass().add("polypet-window");
        pane.getStylesheets().add(stylesheet());
        pane.setHeader(WindowHeader.form(title, icon));
    }

    private static String stylesheet() {
        try (var css = WindowFrame.class.getResourceAsStream("window-frame.css")) {
            if (css == null) throw new IOException("缺少窗口标题栏样式");
            return "data:text/css;base64," + Base64.getEncoder().encodeToString(css.readAllBytes());
        } catch (IOException failure) {
            throw new UncheckedIOException("无法加载窗口标题栏", failure);
        }
    }

    /** 只从标题、图标或空白处开始拖动，按钮及附加操作保留自己的鼠标手势。 */
    static void draggable(Node grip) {
        grip.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY || interactive((Node) event.getTarget(), grip)) return;
            var window = grip.getScene().getWindow();
            if (window instanceof Stage stage && stage.isResizable()) {
                if (event.getClickCount() == 2) {
                    WindowZoom.toggle(stage);
                    return;
                }
                if (WindowZoom.active(stage)) return;
            }
            double dx = window.getX() - event.getScreenX();
            double dy = window.getY() - event.getScreenY();
            grip.setOnMouseDragged(drag -> {
                if (!drag.isPrimaryButtonDown()) return;
                var screens = Screen.getScreensForRectangle(drag.getScreenX(), drag.getScreenY(), 1, 1);
                if (screens.isEmpty()) return;
                var area = screens.getFirst().getVisualBounds();
                double maxX = Math.max(area.getMinX(), area.getMaxX() - window.getWidth());
                double maxY = Math.max(area.getMinY(), area.getMaxY() - window.getHeight());
                window.setX(Math.clamp(drag.getScreenX() + dx, area.getMinX(), maxX));
                window.setY(Math.clamp(drag.getScreenY() + dy, area.getMinY(), maxY));
            });
        });
        grip.setOnMouseReleased(event -> grip.setOnMouseDragged(null));
    }

    private static boolean interactive(Node node, Node grip) {
        for (; node != null && node != grip; node = node.getParent()) {
            if (node instanceof ButtonBase || node.getStyleClass().contains("window-actions")) return true;
        }
        return false;
    }
}
