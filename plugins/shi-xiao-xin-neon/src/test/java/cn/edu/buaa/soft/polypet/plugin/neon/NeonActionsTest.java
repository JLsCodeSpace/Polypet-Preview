package cn.edu.buaa.soft.polypet.plugin.neon;

import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class NeonActionsTest {
    @Test void eachThumbnailPlaysTheCorrespondingActionEvenOnRepeat() throws Exception {
        var pack = NeonPack.load();
        var check = new FutureTask<Void>(() -> {
            var requests = new ArrayList<Gesture>();
            var actions = new NeonActions("士小信", requests::add);
            actions.open();
            var panel = (Stage) Window.getWindows().getFirst();
            var root = panel.getScene().getRoot();
            var buttons = root.lookupAll("GridPane .button").stream().map(Button.class::cast).toList();
            assertEquals(8, buttons.size());
            for (var gesture : Gesture.values()) {
                var button = buttons.stream().filter(b -> gesture.label.equals(b.getText()))
                        .findFirst().orElseThrow();
                assertNotNull(button.getGraphic());
                assertTrue(pack.animation(gesture.id).isPresent());
                button.fire();
                button.fire();
                assertEquals(java.util.List.of(gesture, gesture), requests);
                requests.clear();
            }
            ((Button) root.lookup(".window-minimize")).fire();
            assertTrue(panel.isIconified());
            actions.open();
            assertFalse(panel.isIconified());
            assertSame(panel, Window.getWindows().getFirst());
            ((Button) root.lookup(".window-close")).fire();
            assertFalse(panel.isShowing());
            assertTrue(requests.isEmpty());
            return null;
        });
        Platform.startup(check);
        try {
            check.get(15, TimeUnit.SECONDS);
        } finally {
            Platform.exit();
        }
    }
}
