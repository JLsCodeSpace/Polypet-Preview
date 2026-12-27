package cn.edu.buaa.soft.polypet.plugin.petwindow;

import com.sun.javafx.scene.input.DragboardHelper;
import com.sun.javafx.tk.TKClipboard;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.scene.Scene;
import javafx.scene.input.DataFormat;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.PickResult;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Pane;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileDropControllerTest {
    @BeforeAll
    static void startFx() throws InterruptedException {
        FxThread.start();
    }

    @Test
    void copyDropUsesTheSceneAndDeliversExactlyOneImmutableBatch() throws Exception {
        onFx(() -> {
            var context = new FakeContext();
            var changes = new ArrayList<String>();
            var drops = new ArrayList<List<Path>>();
            var scene = new Scene(new Pane());
            var controller = new FileDropController(context, changes::add, () -> changes.add("exit"), () -> { });
            controller.attach(scene);
            controller.register("mouth-open", drops::add);
            List<Path> paths = List.of(Path.of("screenshot.png").toAbsolutePath(), Path.of("report.txt").toAbsolutePath());
            Dragboard board = board(paths, Set.of(TransferMode.COPY, TransferMode.MOVE));

            assertEquals(TransferMode.COPY, fire(scene, DragEvent.DRAG_OVER, board, TransferMode.MOVE)
                    .getAcceptedTransferMode());
            fire(scene, DragEvent.DRAG_OVER, board, TransferMode.COPY);
            assertEquals(List.of("mouth-open"), changes);
            assertTrue(fire(scene, DragEvent.DRAG_DROPPED, board, TransferMode.COPY).isDropCompleted());
            assertEquals(List.of("mouth-open", "exit"), changes);
            assertEquals(List.of(paths), drops);
            assertThrows(UnsupportedOperationException.class, () -> drops.getFirst().add(Path.of("other")));
            controller.detach(scene);
            context.close();
            context.runUi();
        });
    }

    @Test
    void exitAndUnregistrationEndHoverAndRejectFurtherEvents() throws Exception {
        onFx(() -> {
            var context = new FakeContext();
            var changes = new ArrayList<String>();
            var scene = new Scene(new Pane());
            var controller = new FileDropController(context, changes::add, () -> changes.add("exit"),
                    () -> changes.add("unregistered"));
            controller.attach(scene);
            var registration = controller.register("mouth-open", paths -> false);
            assertThrows(IllegalStateException.class, () -> controller.register("mouth-open", paths -> true));
            List<Path> paths = List.of(Path.of("report.txt").toAbsolutePath());
            Dragboard moveOnly = board(paths, Set.of(TransferMode.MOVE));
            Dragboard copy = board(paths, Set.of(TransferMode.COPY));
            assertFalse(fire(scene, DragEvent.DRAG_OVER, moveOnly, TransferMode.MOVE).isAccepted());
            fire(scene, DragEvent.DRAG_OVER, copy, TransferMode.COPY);
            fire(scene, DragEvent.DRAG_EXITED, copy, TransferMode.COPY);
            fire(scene, DragEvent.DRAG_EXITED, copy, TransferMode.COPY);
            fire(scene, DragEvent.DRAG_OVER, copy, TransferMode.COPY);
            registration.dispose();
            context.runUi();
            assertEquals(List.of("mouth-open", "exit", "mouth-open", "exit", "unregistered"), changes);
            assertFalse(fire(scene, DragEvent.DRAG_OVER, copy, TransferMode.COPY).isAccepted());
            controller.detach(scene);
            context.close();
            context.runUi();
        });
    }

    private static DragEvent fire(Scene scene, EventType<DragEvent> type, Dragboard board, TransferMode mode) {
        var event = new DragEvent(scene, scene, type, board, 1, 1, 1, 1, mode, null, null,
                new PickResult(scene.getRoot(), 1, 1));
        Event.fireEvent(scene, event);
        return event;
    }

    /** 独立模拟 Dragboard，避免在测试 JVM 中修改 Windows 的系统剪贴板。 */
    private static Dragboard board(List<Path> paths, Set<TransferMode> modes) {
        TKClipboard peer = (TKClipboard) Proxy.newProxyInstance(TKClipboard.class.getClassLoader(),
                new Class<?>[]{TKClipboard.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "hasContent" -> DataFormat.FILES.equals(args[0]);
                    case "getContent" -> paths.stream().map(Path::toFile).toList();
                    case "getTransferModes" -> modes;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return DragboardHelper.createDragboard(peer);
    }

    private static void onFx(Runnable scenario) throws Exception {
        var task = new FutureTask<>(scenario, null);
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }
}
