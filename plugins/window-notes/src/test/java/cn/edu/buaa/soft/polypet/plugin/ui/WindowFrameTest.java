package cn.edu.buaa.soft.polypet.plugin.ui;

import javafx.application.Platform;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.TraversalDirection;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class WindowFrameTest {
    @BeforeAll static void start() {
        Platform.startup(() -> Platform.setImplicitExit(false));
    }

    @AfterAll static void stop() {
        Platform.exit();
    }

    @Test void minimizeKeepsWindowAndCloseHonoursVeto() throws Exception {
        onFx(() -> {
            var stage = new Stage();
            try {
                var action = new Button("设置");
                var bar = WindowHeader.window("管理窗口便签", "M2 2 H20 V20 H2 Z", action);
                var scene = new Scene(new VBox(bar), 450, 160);
                stage.setResizable(false);
                WindowFrame.install(stage, scene);
                stage.show();
                assertEquals(StageStyle.TRANSPARENT, stage.getStyle());
                assertEquals(38, bar.lookup(".window-tile").getLayoutBounds().getWidth(), 1);
                var minimize = (Button) bar.lookup(".window-minimize");
                var close = (Button) bar.lookup(".window-close");
                assertEquals("最小化", minimize.getAccessibleText());
                assertEquals("关闭", close.getAccessibleText());
                assertTrue(minimize.localToScene(minimize.getBoundsInLocal()).getMaxX()
                        < close.localToScene(close.getBoundsInLocal()).getMinX());
                double x = stage.getX();
                action.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 250, 32, 0));
                action.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, 250, 32, 25));
                assertEquals(x, stage.getX(), 1);
                minimize.fire();
                minimize.fire();
                assertTrue(stage.isIconified());
                assertTrue(stage.isShowing());
                stage.setIconified(false);
                stage.setOnCloseRequest(event -> event.consume());
                close.fire();
                assertTrue(stage.isShowing());
                stage.setOnCloseRequest(null);
                close.fire();
                assertFalse(stage.isShowing());
            } finally {
                stage.close();
            }
        });
    }

    @Test void formsHaveNoMinimizeAndResizeStopsAtMinimum() throws Exception {
        onFx(() -> {
            var stage = new Stage();
            try {
                var bar = WindowHeader.form("新建监看", "M2 2 H20 V20 H2 Z");
                var root = new VBox(bar);
                stage.setMinWidth(360);
                WindowFrame.install(stage, new Scene(root, 440, 240));
                stage.show();
                assertNull(bar.lookup(".window-minimize"));
                double right = stage.getX() + stage.getWidth();
                root.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 2, 90, 0));
                root.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, 2, 90, 190));
                root.fireEvent(mouse(MouseEvent.MOUSE_RELEASED, 2, 90, 190));
                assertEquals(360, stage.getWidth(), 1);
                assertEquals(right, stage.getX() + stage.getWidth(), 1);
                double x = stage.getX();
                bar.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 100, 30, 0));
                bar.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, 100, 30, -25));
                bar.fireEvent(mouse(MouseEvent.MOUSE_RELEASED, 100, 30, -25));
                assertEquals(x - 25, stage.getX(), 1);
            } finally {
                stage.close();
            }
        });
    }

    @Test void doubleClickFillsWorkAreaAndRestores() throws Exception {
        onFx(() -> {
            var stage = new Stage();
            try {
                var bar = WindowHeader.window("资料暂存区", "M2 2 H20 V20 H2 Z");
                var root = new VBox(bar);
                WindowFrame.install(stage, new Scene(root, 440, 240));
                stage.show();
                double x = stage.getX(), y = stage.getY();
                var area = Screen.getPrimary().getVisualBounds();
                for (int round = 0; round < 2; round++) {
                    bar.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 100, 30, 0, 2));
                    assertBounds(stage, area.getMinX(), area.getMinY(), area.getWidth(), area.getHeight());
                    bar.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 100, 30, 0));
                    bar.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, 100, 30, 40));
                    root.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 2, 90, 0));
                    root.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, 2, 90, 40));
                    assertBounds(stage, area.getMinX(), area.getMinY(), area.getWidth(), area.getHeight());
                    bar.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 100, 30, 0, 2));
                    assertBounds(stage, x, y, 440, 240);
                }
            } finally {
                stage.close();
            }
        });
    }

    @Test void windowButtonsNeverTakeFocus() throws Exception {
        onFx(() -> {
            var stage = new Stage();
            try {
                var bar = WindowHeader.window("监看设置", WindowHeader.SETTINGS_ICON);
                var content = new Button("复制配对码");
                WindowFrame.install(stage, new Scene(new VBox(bar, content), 440, 240));
                stage.show();
                var minimize = (Button) bar.lookup(".window-minimize");
                assertFalse(minimize.isFocusTraversable());
                assertFalse(bar.lookup(".window-close").isFocusTraversable());
                bar.requestFocus();
                assertTrue(bar.requestFocusTraversal(TraversalDirection.NEXT));
                assertSame(content, stage.getScene().getFocusOwner());
            } finally {
                stage.close();
            }
        });
    }

    @Test void headerShowsResizeCursorOnlyAtTheEdge() throws Exception {
        onFx(() -> {
            var stage = new Stage();
            try {
                var bar = WindowHeader.window("资料暂存区", "M2 2 H20 V20 H2 Z");
                WindowFrame.install(stage, new Scene(new VBox(bar), 440, 240));
                stage.show();
                assertEquals(Cursor.MOVE, bar.getCursor());
                bar.fireEvent(mouse(MouseEvent.MOUSE_MOVED, 100, 2, 0));
                assertEquals(Cursor.N_RESIZE, bar.getCursor());
                bar.fireEvent(mouse(MouseEvent.MOUSE_MOVED, 2, 2, 0));
                assertEquals(Cursor.NW_RESIZE, bar.getCursor());
                bar.fireEvent(mouse(MouseEvent.MOUSE_MOVED, 100, 30, 0));
                assertEquals(Cursor.MOVE, bar.getCursor());
                bar.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 100, 30, 0, 2));
                bar.fireEvent(mouse(MouseEvent.MOUSE_MOVED, 100, 2, 0));
                assertEquals(Cursor.MOVE, bar.getCursor(), "最大化时边缘不能缩放");
            } finally {
                stage.close();
            }
        });
    }

    private static void assertBounds(Stage stage, double x, double y, double width, double height) {
        assertEquals(x, stage.getX(), 1);
        assertEquals(y, stage.getY(), 1);
        assertEquals(width, stage.getWidth(), 1);
        assertEquals(height, stage.getHeight(), 1);
    }

    private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type, double x, double y, double dx) {
        return mouse(type, x, y, dx, 1);
    }

    private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type, double x, double y, double dx, int clicks) {
        return new MouseEvent(type, x, y, 300 + dx, 200, MouseButton.PRIMARY, clicks,
                false, false, false, false, type != MouseEvent.MOUSE_RELEASED,
                false, false, false, false, false, null);
    }

    private static void onFx(Runnable test) throws Exception {
        var task = new FutureTask<>(test, null);
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }
}
