package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import javafx.scene.image.WritableImage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StagingSessionTest {
    @TempDir
    Path temporary;
    private final LinkedBlockingQueue<Runnable> ui = new LinkedBlockingQueue<>();
    private final StagingWork work = new StagingWork();

    @AfterEach
    void dispose() {
        work.dispose();
    }

    @Test
    void aDropOrPasteCannotUseTheOldMoveSettingWhileSaving() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("source.txt"), "保留原件");
        var store = new StagingStore(() -> data, work);
        store.savePreferences(new StagingPreferences(StagingPreferences.Intake.MOVE, StagingPreferences.Intake.MOVE,
                StagingPreferences.Output.COPY, StagingPreferences.Output.COPY, StagingPreferences.Output.COPY));
        var session = new StagingSession(context(data), proxy(Pet.class, (object, method, args) -> null));

        try {
            session.start();
            assertFalse(session.dropFiles(List.of(source)));
            nextUi(); // 跳过需要 JavaFX 窗口的 HUD 构造。
            nextUi().run();
            nextUi().run();
            assertEquals(StagingPreferences.Intake.MOVE, session.preferences().drop());

            session.savePreferences(StagingPreferences.DEFAULT);
            assertTrue(session.settingsPending());
            assertFalse(session.dropFiles(List.of(source)));
            session.pasteFiles(List.of(source));
            assertFalse(session.canDrag());
            nextUi().run();
            nextUi().run();
            assertFalse(session.settingsPending());
            assertTrue(store.snapshot().isEmpty());
            assertTrue(session.dropFiles(List.of(source)));
            nextUi().run();
            nextUi().run();
            assertEquals("保留原件", Files.readString(source));
            var reopened = new StagingStore(() -> data, work);
            assertEquals(List.of(source), reopened.refresh().stream().map(StagingRow::source).toList());
        } finally {
            session.stop();
        }
    }

    @Test
    void repeatedImagePasteRequestsOneSnapshotUntilTheFirstSaveCompletes() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        var session = new StagingSession(context(data), proxy(Pet.class, (object, method, args) -> null));
        var clipboard = new StagingClipboard(session);
        WritableImage screenshot = new WritableImage(2, 1);
        screenshot.getPixelWriter().setArgb(0, 0, 0xFF123456);
        screenshot.getPixelWriter().setArgb(1, 0, 0x8000FF00);

        try {
            clipboard.pasteImage(() -> screenshot);
            clipboard.pasteImage(() -> { throw new AssertionError("第一张尚未保存，不应再读取剪贴板"); });
            nextUi().run();
            nextUi().run();

            var store = new StagingStore(() -> data, work);
            Path png = store.refresh().getFirst().source();
            var saved = ImageIO.read(png.toFile());
            assertEquals(0xFF123456, saved.getRGB(0, 0));
            assertEquals(0x8000FF00, saved.getRGB(1, 0));

            clipboard.pasteImage(() -> screenshot);
            nextUi().run();
            nextUi().run();
            assertEquals(2, new StagingStore(() -> data, work).refresh().size());
        } finally {
            session.stop();
        }
    }

    private Context context(Path data) {
        Logger logger = proxy(Logger.class, (object, method, args) -> null);
        return proxy(Context.class, (object, method, args) -> switch (method.getName()) {
            case "dataDir" -> data;
            case "logger" -> logger;
            case "ui" -> {
                ui.add((Runnable) args[0]);
                yield null;
            }
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    private Runnable nextUi() throws InterruptedException {
        Runnable next = ui.poll(5, TimeUnit.SECONDS);
        assertNotNull(next);
        return next;
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handlers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handlers));
    }
}
