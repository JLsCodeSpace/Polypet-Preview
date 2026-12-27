package cn.edu.buaa.soft.polypet.plugin.watcher;

import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.stage.Window;
import javafx.scene.layout.Region;
import javafx.scene.Scene;
import javafx.scene.shape.Polygon;
import javafx.stage.Screen;
import javafx.stage.Stage;

/** 迁移前的同步跟随对照。真实托管卡片另由 OverlayFxTest 验证帧合并后的坐标。 */
final class WatchBubble {
    static Follow track(Stage stage, Region anchor, Polygon tail, java.util.function.BooleanSupplier enabled) {
        return new Follow(stage,anchor,tail,enabled);
    }

    /** 观察者模式。直接响应桌宠的横纵坐标，隐藏后解除监听，避免定时轮询和引用残留。 */
    static final class Follow {
        private final java.util.List<ObservableValue<?>> sources;
        private final ChangeListener<Object> moved;
        private final Runnable sync;
        private boolean active;

        Follow(Stage stage, Region anchor, Polygon tail, java.util.function.BooleanSupplier enabled) {
            sync=() -> { if (enabled.getAsBoolean()) position(stage,anchor,tail); };
            moved=(observable,before,after) -> sync.run();
            if (anchor==null) {
                sources=java.util.List.of();
                return;
            }
            var owner=anchor.sceneProperty().flatMap(Scene::windowProperty);
            sources=java.util.List.of(owner.flatMap(Window::xProperty),owner.flatMap(Window::yProperty),
                    anchor.localToSceneTransformProperty(),anchor.boundsInLocalProperty(),
                    stage.widthProperty(),stage.heightProperty());
        }

        void start() {
            if (active) return;
            active=true;
            sources.forEach(source -> source.addListener(moved));
            sync.run();
        }

        void stop() {
            if (!active) return;
            active=false;
            sources.forEach(source -> source.removeListener(moved));
        }
    }

    static void position(Stage window, Region anchor, Polygon tail) {
        if (anchor == null) return;
        var b = anchor.localToScreen(anchor.getBoundsInLocal());
        if (b == null) return;
        var screen = Screen.getScreensForRectangle(b.getCenterX(),b.getCenterY(),1,1)
                .stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();
        double width = window.getWidth(), height = window.getHeight();
        double x = Math.clamp(b.getCenterX()-width/2,screen.getMinX(),
                Math.max(screen.getMinX(),screen.getMaxX()-width));
        double y = b.getMinY()-height-6;
        boolean below = y < screen.getMinY();
        if (below) y = Math.max(screen.getMinY(),Math.min(b.getMaxY()+6,screen.getMaxY()-height));
        if (tail != null) {
            tail.setScaleY(below ? -1 : 1);
            tail.setTranslateY(below ? -height+11 : 0);
            tail.setTranslateX(Math.clamp(b.getCenterX()-x-width/2,22-width/2,width/2-22));
        }
        if (Math.abs(window.getX()-x)>.5) window.setX(x);
        if (Math.abs(window.getY()-y)>.5) window.setY(y);
    }

}
