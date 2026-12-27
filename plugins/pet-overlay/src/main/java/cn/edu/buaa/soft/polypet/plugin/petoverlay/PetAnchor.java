package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import javafx.beans.InvalidationListener;
import javafx.scene.Scene;
import javafx.scene.layout.Region;
import javafx.stage.Screen;
import javafx.stage.Window;
import java.util.Comparator;

/** HUD 中仅有此透明定位点。实际尺寸取缩放后的窗口，桌宠隐藏仍保留位置订阅。 */
final class PetAnchor {
    private final Region anchor = new Region();
    private final InvalidationListener listener;

    PetAnchor(Runnable request) {
        anchor.setManaged(false);
        anchor.setMouseTransparent(true);
        listener = ignored -> request.run();
        anchor.sceneProperty().addListener(listener);
        Screen.getScreens().addListener(listener);
    }

    Region node() { return anchor; }

    Window owner() {
        Scene scene = anchor.getScene();
        return scene == null ? null : scene.getWindow();
    }

    Rect area(Rect pet) {
        var screen = Screen.getScreens().stream().max(Comparator.comparingDouble(s -> {
            var b = s.getBounds();
            return Math.max(0, Math.min(b.getMaxX(),pet.right())-Math.max(b.getMinX(),pet.x()))
                    * Math.max(0, Math.min(b.getMaxY(),pet.bottom())-Math.max(b.getMinY(),pet.y()));
        })).orElse(Screen.getPrimary());
        var b = screen.getVisualBounds();
        return new Rect(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
    }

    void close() {
        anchor.sceneProperty().removeListener(listener);
        Screen.getScreens().removeListener(listener);
    }
}
