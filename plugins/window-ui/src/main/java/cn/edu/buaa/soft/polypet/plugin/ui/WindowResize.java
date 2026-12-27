package cn.edu.buaa.soft.polypet.plugin.ui;

import javafx.scene.Cursor;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;

/** 透明舞台没有系统边框。在边缘按下时固定对边位置，避免拖到最小尺寸后窗口继续平移。 */
final class WindowResize {
    private static final int EDGE = 6;
    private final Stage stage;
    private int horizontal;
    private int vertical;
    private double x, y, width, height, pressX, pressY;

    private WindowResize(Stage stage) {
        this.stage = stage;
    }

    static void install(Stage stage) {
        var resize = new WindowResize(stage);
        var scene = stage.getScene();
        scene.addEventFilter(MouseEvent.MOUSE_MOVED, e -> scene.setCursor(resize.cursor(e)));
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, resize::press);
        scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, resize::drag);
        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (e.getButton() == MouseButton.PRIMARY) resize.horizontal = resize.vertical = 0;
        });
    }

    private static int edge(double position, double size) {
        return position < EDGE ? -1 : position > size - EDGE ? 1 : 0;
    }

    private Cursor cursor(MouseEvent event) {
        if (WindowZoom.active(stage)) return null;
        int h = edge(event.getSceneX(), stage.getWidth());
        int v = edge(event.getSceneY(), stage.getHeight());
        if (v < 0) return h < 0 ? Cursor.NW_RESIZE : h > 0 ? Cursor.NE_RESIZE : Cursor.N_RESIZE;
        if (v > 0) return h < 0 ? Cursor.SW_RESIZE : h > 0 ? Cursor.SE_RESIZE : Cursor.S_RESIZE;
        return h < 0 ? Cursor.W_RESIZE : h > 0 ? Cursor.E_RESIZE : null;
    }

    private void press(MouseEvent event) {
        if (event.getButton() != MouseButton.PRIMARY || WindowZoom.active(stage)) return;
        width = stage.getWidth();
        height = stage.getHeight();
        horizontal = edge(event.getSceneX(), width);
        vertical = edge(event.getSceneY(), height);
        if (horizontal == 0 && vertical == 0) return;
        pressX = event.getScreenX();
        pressY = event.getScreenY();
        x = stage.getX();
        y = stage.getY();
        event.consume();
    }

    private void drag(MouseEvent event) {
        if (!event.isPrimaryButtonDown() || (horizontal == 0 && vertical == 0)) return;
        if (horizontal != 0) {
            double next = Math.max(stage.getMinWidth(), width + horizontal * (event.getScreenX() - pressX));
            if (horizontal < 0) stage.setX(x + width - next);
            stage.setWidth(next);
        }
        if (vertical != 0) {
            double next = Math.max(stage.getMinHeight(), height + vertical * (event.getScreenY() - pressY));
            if (vertical < 0) stage.setY(y + height - next);
            stage.setHeight(next);
        }
        event.consume();
    }
}
