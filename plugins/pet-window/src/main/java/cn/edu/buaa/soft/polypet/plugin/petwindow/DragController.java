package cn.edu.buaa.soft.polypet.plugin.petwindow;

import javafx.scene.Node;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import java.util.Objects;

/**
 * 用鼠标左键拖动桌宠。按下后几乎没动就松开算单击；拖到哪里由 {@link PetWindow} 限制在屏幕内。
 * 只在 JavaFX 线程上使用。
 */
final class DragController {

    /** 拖动过程中要通知的事。 */
    interface Listener {

        /** 移动超过了单击的容差，正式开始拖动。 */
        void dragStarted();

        /** 拖动后松手。 */
        void dropped();

        /** 没有拖动，是一次单击；参数是屏幕坐标。 */
        void clicked(double screenX, double screenY);
    }

    /** 每个方向移动不超过这么多像素，仍算单击。 */
    private static final double CLICK_SLOP = 4;

    private final PetWindow window;
    private final Listener listener;
    private double pressX;
    private double pressY;
    private double startX;
    private double startY;
    private boolean pressed;
    private boolean dragging;

    DragController(Node handle, PetWindow window, Listener listener) {
        this.window = Objects.requireNonNull(window, "窗口");
        this.listener = Objects.requireNonNull(listener, "监听者");
        handle.setOnMousePressed(this::pressed);
        handle.setOnMouseDragged(this::dragged);
        handle.setOnMouseReleased(this::released);
    }

    private void pressed(MouseEvent event) {
        if (event.getButton() != MouseButton.PRIMARY) {
            return;
        }
        pressX = event.getScreenX();
        pressY = event.getScreenY();
        startX = window.x();
        startY = window.y();
        pressed = true;
        dragging = false;
    }

    private void dragged(MouseEvent event) {
        if (!pressed || !event.isPrimaryButtonDown()) {
            return;
        }
        double dx = event.getScreenX() - pressX;
        double dy = event.getScreenY() - pressY;
        if (!dragging) {
            if (Math.abs(dx) <= CLICK_SLOP && Math.abs(dy) <= CLICK_SLOP) {
                return;
            }
            dragging = true;
            listener.dragStarted();
        }
        window.moveTo(startX + dx, startY + dy);
    }

    private void released(MouseEvent event) {
        if (event.getButton() != MouseButton.PRIMARY || !pressed) {
            return;
        }
        pressed = false;
        if (dragging) {
            dragging = false;
            listener.dropped();
        } else {
            listener.clicked(event.getScreenX(), event.getScreenY());
        }
    }
}
