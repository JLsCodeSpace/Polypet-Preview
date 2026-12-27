package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

import java.util.function.Consumer;

/**
 * 36×20 的启停开关。JavaFX 没有现成的开关控件，用轨道和滑块两个 {@link Region} 组合出来，外观全在样式表里。
 *
 * <p>启停是异步的：点击后开关立刻翻到目标位置并进入「忙」状态，不再响应点击，直到界面按内核的新快照重建。
 * 这样快速连点只会发出一次请求。
 */
final class ToggleSwitch {

    private static final PseudoClass ON = PseudoClass.getPseudoClass("on");
    private static final PseudoClass BUSY = PseudoClass.getPseudoClass("busy");
    private static final PseudoClass LOCKED = PseudoClass.getPseudoClass("locked");
    private static final double TIP_WIDTH = 320;

    private final StackPane root = new StackPane();
    private final Region thumb = new Region();
    private boolean on;
    private boolean busy;

    /**
     * @param on           当前是否开启
     * @param lockedReason 不能操作的原因，显示为提示；能操作时为 {@code null}
     * @param onToggle     用户点击后收到目标状态
     */
    ToggleSwitch(boolean on, String lockedReason, Consumer<Boolean> onToggle) {
        this.on = on;
        Region track = new Region();
        track.getStyleClass().add("switch-track");
        thumb.getStyleClass().add("switch-thumb");
        root.getChildren().addAll(track, thumb);
        root.getStyleClass().add("switch");
        root.setAlignment(Pos.CENTER_LEFT);
        root.setMinSize(36, 20);
        root.setMaxSize(36, 20);
        boolean locked = lockedReason != null;
        root.pseudoClassStateChanged(LOCKED, locked);
        if (locked) {
            Tooltip tip = new Tooltip(lockedReason);
            tip.setWrapText(true);
            tip.setMaxWidth(TIP_WIDTH);
            Tooltip.install(root, tip);
        } else {
            root.setCursor(Cursor.HAND);
        }
        root.setOnMouseClicked(event -> {
            event.consume();
            if (locked || busy) {
                return;
            }
            busy = true;
            this.on = !this.on;
            render();
            onToggle.accept(this.on);
        });
        render();
    }

    Node node() {
        return root;
    }

    private void render() {
        root.pseudoClassStateChanged(ON, on);
        root.pseudoClassStateChanged(BUSY, busy);
        thumb.setTranslateX(on ? 18 : 2);
    }
}
