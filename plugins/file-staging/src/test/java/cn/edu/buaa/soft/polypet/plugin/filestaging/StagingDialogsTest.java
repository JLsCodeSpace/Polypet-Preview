package cn.edu.buaa.soft.polypet.plugin.filestaging;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ListView;
import javafx.scene.layout.Pane;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@EnabledOnOs(OS.WINDOWS)
@Timeout(20)
class StagingDialogsTest {
    private static final String SAVE_TITLE = "暂存区测试 · 选择保存位置";
    private static final int WM_COMMAND = 0x0111;
    private static final int ID_OK = 1;

    @BeforeAll
    static void startJavaFx() throws InterruptedException {
        var ready = new CountDownLatch(1);
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            ready.countDown();
        });
        assertTrue(ready.await(5, TimeUnit.SECONDS));
    }

    @AfterAll
    static void stopJavaFx() {
        Platform.exit();
    }

    @Test
    void stagingPromptOnlyBlocksItsOwner() throws Exception {
        onFx(() -> {
            Stage other = showOwner();
            other.setTitle("独立窗口");
            Stage owner = showOwner();
            var dialogs = new StagingDialogs(owner, null);
            try {
                var windows = User32.INSTANCE;
                HWND otherWindow = findWindow(titled(other.getTitle()));
                HWND ownerWindow = findWindow(titled(owner.getTitle()));
                assertNotNull(otherWindow);
                assertNotNull(ownerWindow);
                assertTrue(windows.IsWindowEnabled(otherWindow));
                dialogs.remove(StagedEntry.managed("截图.png", 1));
                assertFalse(windows.IsWindowEnabled(ownerWindow));
                assertTrue(windows.IsWindowEnabled(otherWindow));
                dialogs.close();
                assertTrue(windows.IsWindowEnabled(ownerWindow));
            } finally {
                dialogs.close();
                owner.close();
                other.close();
            }
        }).get(5, TimeUnit.SECONDS);
    }

    @Test
    void closingTheDeletePromptDoesNotConfirmDeletion() throws Exception {
        onFx(() -> {
            Stage owner = showOwner();
            try {
                var dialog = StagingRecoveryDialog.confirmDelete(owner, "截图.png");
                dialog.show();
                var pane = dialog.getDialogPane();
                var delete = (Button) pane.lookupButton(StagingRecoveryDialog.DELETE);
                assertFalse(delete.isDefaultButton());
                assertNull(pane.lookup(".window-minimize"));
                ((Button) pane.lookup(".window-close")).fire();
                assertFalse(dialog.isShowing());
                assertTrue(dialog.getResult().getButtonData().isCancelButton());
            } finally {
                owner.close();
            }
        }).get(5, TimeUnit.SECONDS);
    }

    @Test
    void recoveryRequiresAnExplicitSelectionAndUsesTheIdOfTheChosenFile() throws Exception {
        var first = StagedEntry.managed("报告.pdf", 1);
        var second = StagedEntry.managed("报告.pdf", 2);
        onFx(() -> {
            Stage owner = showOwner();
            try {
                var dialog = new StagingRecoveryDialog(owner, List.of(first, second));
                dialog.show();
                var pane = dialog.getDialogPane();
                var restore = (Button) pane.lookupButton(pane.getButtonTypes().stream()
                        .filter(type -> type.getButtonData().isDefaultButton()).findFirst().orElseThrow());
                var list = (ListView<?>) pane.lookup(".recovery-list");
                assertTrue(restore.isDisabled());
                list.getSelectionModel().select(0);
                assertFalse(restore.isDisabled());
                restore.fire();
                assertEquals(second.id(), dialog.getResult());
            } finally {
                owner.close();
            }
        }).get(5, TimeUnit.SECONDS);
    }

    @ParameterizedTest
    @EnumSource(EntryPoint.class)
    void closingTheOwnerAlsoCancelsItsNativeChooser(EntryPoint entryPoint) throws Exception {
        var owner = new AtomicReference<Stage>();
        var dialogs = new AtomicReference<StagingDialogs>();
        var opened = onFx(() -> {
            Stage stage = showOwner();
            owner.set(stage);
            // 关闭应取消选择，任何文件操作回调都会使测试失败。
            dialogs.set(new StagingDialogs(stage, null));
            entryPoint.open(dialogs.get());
        });

        HWND window = waitForDialog(entryPoint.title);
        User32 windows = User32.INSTANCE;
        try {
            onFx(() -> {
                dialogs.get().close();
                owner.get().close();
            }).get(5, TimeUnit.SECONDS);
            opened.get(5, TimeUnit.SECONDS);
            assertFalse(windows.IsWindow(window));
        } finally {
            closeIfOpen(window);
        }
    }

    @Test
    void confirmingSaveStillReturnsTheSelectedPath(@TempDir Path directory) throws Exception {
        Path target = directory.resolve("result.zip");
        var save = showSaveDialog(target);
        HWND window = waitForDialog(SAVE_TITLE);
        try {
            accept(window);
            save.opened().get(5, TimeUnit.SECONDS);
            assertEquals(target, save.selection().get().toPath());
            assertFalse(Files.exists(target));
        } finally {
            closeIfOpen(window);
        }
    }

    @Test
    void closingAlsoCancelsTheNativeOverwriteConfirmation(@TempDir Path directory) throws Exception {
        Path target = Files.writeString(directory.resolve("existing.zip"), "已有文件");
        var save = showSaveDialog(target);
        HWND window = waitForDialog(SAVE_TITLE);
        HWND confirmation = null;
        try {
            accept(window);
            var windows = User32.INSTANCE;
            confirmation = waitForWindow(candidate ->
                    window.equals(windows.GetWindow(candidate, new DWORD(WinUser.GW_OWNER))), "覆盖确认");
            onFx(() -> save.dialog().get().close()).get(5, TimeUnit.SECONDS);
            save.opened().get(5, TimeUnit.SECONDS);
            assertFalse(windows.IsWindow(window));
            assertFalse(windows.IsWindow(confirmation));
            assertNull(save.selection().get());
            assertEquals("已有文件", Files.readString(target));
        } finally {
            closeIfOpen(confirmation);
            closeIfOpen(window);
        }
    }

    private static ActiveSave showSaveDialog(Path target) {
        var dialog = new AtomicReference<WindowsFileDialog>();
        var selection = new AtomicReference<File>();
        var opened = onFx(() -> {
            Stage owner = showOwner();
            try {
                var chooser = new FileChooser();
                chooser.setTitle(SAVE_TITLE);
                chooser.setInitialDirectory(target.getParent().toFile());
                chooser.setInitialFileName(target.getFileName().toString());
                dialog.set(new WindowsFileDialog(owner.getTitle(), SAVE_TITLE));
                selection.set(dialog.get().show(() -> chooser.showSaveDialog(owner)));
            } finally {
                owner.close();
            }
        });
        return new ActiveSave(dialog, selection, opened);
    }

    private static Stage showOwner() {
        Stage stage = new Stage();
        stage.setTitle("Polypet 暂存区窗口测试");
        stage.setScene(new Scene(new Pane(), 260, 120));
        stage.setOpacity(0);
        stage.setX(-2000);
        stage.setY(-2000);
        stage.show();
        return stage;
    }

    private static void accept(HWND window) {
        User32.INSTANCE.PostMessage(window, WM_COMMAND, new WPARAM(ID_OK), new LPARAM(0));
    }

    private static void closeIfOpen(HWND window) {
        if (window != null && User32.INSTANCE.IsWindow(window)) {
            User32.INSTANCE.PostMessage(window, WinUser.WM_CLOSE, new WPARAM(0), new LPARAM(0));
        }
    }

    private static CompletableFuture<Void> onFx(Runnable task) {
        var completion = new CompletableFuture<Void>();
        Platform.runLater(() -> {
            try {
                task.run();
                completion.complete(null);
            } catch (Throwable failure) {
                completion.completeExceptionally(failure);
            }
        });
        return completion;
    }

    private static HWND waitForDialog(String title) throws InterruptedException {
        return waitForWindow(titled(title), title);
    }

    private static Predicate<HWND> titled(String title) {
        return window -> {
            char[] name = new char[title.length() + 2];
            User32.INSTANCE.GetWindowText(window, name, name.length);
            return title.equals(Native.toString(name));
        };
    }

    private static HWND waitForWindow(Predicate<HWND> matches, String title) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            HWND found = findWindow(matches);
            if (found != null) {
                return found;
            }
            Thread.sleep(25);
        } while (System.nanoTime() < deadline);
        return fail("未打开文件选择窗口：" + title);
    }

    private static HWND findWindow(Predicate<HWND> matches) {
        User32 windows = User32.INSTANCE;
        long pid = ProcessHandle.current().pid();
        var result = new AtomicReference<HWND>();
        windows.EnumWindows((window, ignored) -> {
            var process = new IntByReference();
            windows.GetWindowThreadProcessId(window, process);
            if (process.getValue() == pid && windows.IsWindowVisible(window) && matches.test(window)) {
                result.set(window);
                return false;
            }
            return true;
        }, null);
        return result.get();
    }

    private record ActiveSave(AtomicReference<WindowsFileDialog> dialog, AtomicReference<File> selection,
                              CompletableFuture<Void> opened) {
    }

    private enum EntryPoint {
        ZIP("暂存区测试 · 导出 ZIP"),
        SINGLE_TAKE("暂存区测试 · 取出单个文件"),
        BATCH_TAKE("暂存区测试 · 批量取出 · 2 份文件"),
        RELOCATE("为 staging-dialog-test.txt 重新定位");

        private final String title;

        EntryPoint(String title) {
            this.title = title;
        }

        void open(StagingDialogs dialogs) {
            StagedEntry entry = StagedEntry.managed("staging-dialog-test.txt", 0);
            switch (this) {
                case ZIP -> dialogs.zip(List.of(entry), title);
                case SINGLE_TAKE -> dialogs.take(List.of(entry), title);
                case BATCH_TAKE -> dialogs.take(List.of(entry, StagedEntry.managed("second.txt", 0)),
                        "暂存区测试 · 批量取出");
                case RELOCATE -> dialogs.locate(entry);
            }
        }
    }
}
