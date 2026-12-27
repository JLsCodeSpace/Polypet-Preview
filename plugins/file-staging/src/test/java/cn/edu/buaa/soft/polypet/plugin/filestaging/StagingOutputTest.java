package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Logger;
import javafx.scene.input.TransferMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StagingOutputTest {
    @TempDir
    Path temporary;
    private final StagingWork work = new StagingWork();
    private final LinkedBlockingQueue<String> feedback = new LinkedBlockingQueue<>();

    @AfterEach
    void stop() {
        work.dispose();
    }

    @Test
    void movingSelectedIntoZipLeavesUnselectedAndWritesOnlyRequestedFiles() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path first = Files.writeString(temporary.resolve("first.txt"), "first");
        Path middle = Files.writeString(temporary.resolve("middle.txt"), "middle");
        Path last = Files.writeString(temporary.resolve("last.txt"), "last");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(first, middle, last), 1, StagingPreferences.Intake.REFERENCE);
        List<StagingRow> rows = store.snapshot();
        Path target = temporary.resolve("selected.zip");

        StagingOutput output = output(store);
        output.zip(List.of(rows.getFirst().entry(), rows.getLast().entry()), target, StagingPreferences.Output.MOVE);

        assertTrue(result().contains("移走 2 份"));
        assertFalse(Files.exists(first));
        assertFalse(Files.exists(last));
        assertEquals("middle", Files.readString(middle));
        StagingStore reopened = new StagingStore(() -> data, work);
        assertEquals(rows.get(1).entry(), reopened.snapshot().getFirst().entry());
        try (var zip = new ZipFile(target.toFile())) {
            assertEquals(List.of("first.txt", "last.txt"), zip.stream().map(entry -> entry.getName()).toList());
        }
        List<StagedEntry> recoverable = reopened.recoverable();
        assertEquals(List.of("first.txt", "last.txt"), recoverable.stream().map(StagedEntry::name).toList());
        assertEquals("first", Files.readString(reopened.restore(recoverable.getFirst().id()).source(data)));
    }

    @Test
    void movingOneOfTwoReferencesKeepsTheSourceAndLeavesBothRowsUsable() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("shared.txt"), "共同原件");
        Path target = temporary.resolve("one.zip");
        StagingStore store = new StagingStore(() -> data, work);
        var intake = new StagingIntake(store, work, (_, _) -> { });
        intake.addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);
        intake.addFiles(List.of(source), 2, StagingPreferences.Intake.REFERENCE);
        var entries = store.entries();
        var output = output(store);

        output.zip(List.of(entries.getFirst()), target, StagingPreferences.Output.MOVE);

        assertTrue(result().contains("还有未选中的条目引用原路径"));
        assertEquals("共同原件", Files.readString(source));
        assertEquals(List.of(FileStatus.READY, FileStatus.READY), store.refresh().stream().map(StagingRow::status).toList());
        assertTrue(store.recoverable().isEmpty());
        try (var zip = new ZipFile(target.toFile())) {
            assertEquals(1, zip.size());
            assertNotNull(zip.getEntry("shared.txt"));
        }

        output.zip(entries, temporary.resolve("both.zip"), StagingPreferences.Output.MOVE);

        assertTrue(result().contains("移走 2 份"));
        assertFalse(Files.exists(source));
        assertTrue(store.entries().isEmpty());
        assertEquals(1, store.recoverable().size());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void keepsOriginalWhenPublishedZipDisappearsOrItsContentsChange(boolean changeContents) throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("original.txt"), "原件");
        Path target = temporary.resolve("result.zip");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);
        var editing = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var exported = new CountDownLatch(1);

        try {
            output(store).zip(List.of(store.snapshot().getFirst().entry()), target, StagingPreferences.Output.MOVE);
            assertTrue(work.edit(() -> {
                editing.countDown();
                try {
                    resume.await();
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertTrue(editing.await(5, TimeUnit.SECONDS));
            assertTrue(work.export(exported::countDown));
            assertTrue(exported.await(5, TimeUnit.SECONDS));
            assertTrue(Files.isRegularFile(target));
            if (changeContents) {
                FileTime modified = Files.getLastModifiedTime(target);
                Files.write(target, new byte[Math.toIntExact(Files.size(target))]);
                Files.setLastModifiedTime(target, modified);
            } else {
                Files.delete(target);
            }
        } finally {
            resume.countDown();
        }

        assertTrue(result().contains("无法核对"));
        assertEquals("原件", Files.readString(source));
        assertEquals(1, store.snapshot().size());
        assertTrue(store.recoverable().isEmpty());
    }

    @Test
    void movingTakeCanReplaceTheChosenDestinationAndRecoverTheOriginal() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("original.txt"), "原件");
        Path target = Files.writeString(temporary.resolve("target.txt"), "旧目标");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);

        output(store).take(List.of(store.snapshot().getFirst().entry()), target, StagingPreferences.Output.MOVE);

        String message = result();
        assertTrue(message.contains("移走 1 份"), message);
        assertEquals("原件", Files.readString(target));
        assertFalse(Files.exists(source));
        assertEquals("原件", Files.readString(store.recoverable().getFirst().source(data)));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void movingTakeCanRecoverAfterWindowsProbesTheSavePath() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("original.txt"), "原件");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);
        Path target = Files.createFile(temporary.resolve("target.txt"));
        Files.setAttribute(target, "basic:creationTime", FileTime.from(Instant.parse("2025-05-01T00:00:00Z")));
        Files.delete(target);

        output(store).take(List.of(store.snapshot().getFirst().entry()), target, StagingPreferences.Output.MOVE);

        String message = result();
        assertTrue(message.contains("移走 1 份"), message);
        assertEquals("原件", Files.readString(target));
        assertFalse(Files.exists(source));
        StagedEntry recovered = store.restore(store.recoverable().getFirst().id());
        assertEquals("原件", Files.readString(recovered.source(data)));
        assertTrue(store.recoverable().isEmpty());
    }

    @Test
    void batchMoveVerifiesNumberedDestinationsAndKeepsManagedFilesRecoverable() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("report.txt"), "原件");
        Path other = Files.writeString(Files.createDirectory(temporary.resolve("other")).resolve("report.txt"), "副本");
        Path folder = Files.createDirectory(temporary.resolve("output"));
        Path existing = Files.writeString(folder.resolve("report.txt"), "预先存在");
        StagingStore store = new StagingStore(() -> data, work);
        var intake = new StagingIntake(store, work, (_, _) -> { });
        intake.addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);
        intake.addFiles(List.of(other), 2, StagingPreferences.Intake.COPY);
        List<StagedEntry> rows = store.snapshot().stream().map(StagingRow::entry).toList();

        output(store).take(rows, folder, StagingPreferences.Output.MOVE);

        String message = result();
        assertTrue(message.contains("移走 2 份"), message);
        assertEquals("预先存在", Files.readString(existing));
        assertEquals("原件", Files.readString(folder.resolve("report (2).txt")));
        assertEquals("副本", Files.readString(folder.resolve("report (3).txt")));
        assertTrue(store.snapshot().isEmpty());
        assertEquals(2, store.recoverable().size());
        assertEquals(rows.getLast(), store.restore(rows.getLast().id()));
        assertEquals("副本", Files.readString(store.snapshot().getFirst().source()));
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = TransferMode.class, names = "COPY")
    void anUnconfirmedDragDoesNotForgetAnExternallyRenamedFile(TransferMode outcome) throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("original.txt"), "原件");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);
        List<StagingRow> sent = store.snapshot();
        Path renamed = Files.move(source, temporary.resolve("renamed.txt"));

        output(store).finishDrag(sent, 1, StagingPreferences.Output.MOVE, outcome);

        String message = feedback.poll(5, TimeUnit.SECONDS);
        assertNotNull(message);
        assertTrue(message.contains("条目已保留"), message);
        assertEquals(FileStatus.MISSING, store.refresh().getFirst().status());
        assertEquals("原件", Files.readString(renamed));
    }

    @Test
    void aManagedFileMovedByAnUnconfirmedDragCanBeLocatedAgain() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("original.txt"), "原件");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(source), 1, StagingPreferences.Intake.COPY);
        List<StagingRow> sent = store.snapshot();
        StagingRow row = sent.getFirst();
        assertThrows(IOException.class, () -> store.relocate(row.entry().id(), source));
        Path moved = Files.move(row.source(), temporary.resolve("moved.txt"));

        output(store).finishDrag(sent, 1, StagingPreferences.Output.MOVE, null);
        assertEquals("已取消拖出，条目已保留", feedback.poll(5, TimeUnit.SECONDS));
        assertEquals(FileStatus.MISSING, store.refresh().getFirst().status());
        store.relocate(row.entry().id(), moved);
        StagingRow relocated = store.refresh().getFirst();
        assertEquals(row.entry().id(), relocated.entry().id());
        assertEquals(FileStatus.READY, relocated.status());
        assertFalse(relocated.entry().isManaged());
        assertEquals(moved, relocated.source());
        assertEquals("原件", Files.readString(moved));
    }

    @Test
    void failedZipCommitKeepsSelectedOriginalAndManifest() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("original.txt"), "内容");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);
        Path blocked = Files.createDirectory(temporary.resolve("blocked.zip"));

        output(store).zip(List.of(store.snapshot().getFirst().entry()), blocked, StagingPreferences.Output.MOVE);

        assertTrue(result().contains("失败"));
        assertEquals("内容", Files.readString(source));
        assertEquals(1, new StagingStore(() -> data, work).snapshot().size());
        try (var children = Files.list(temporary)) {
            assertFalse(children.anyMatch(path -> path.getFileName().toString().startsWith(".polypet-")));
        }
    }

    @Test
    void aSelectedExportCannotReplaceAnUnselectedStagedOriginal() throws Exception {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("original.txt"), "内容");
        Path destination = Files.writeString(temporary.resolve("unselected.zip"), "已有压缩包");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(source, destination), 1, StagingPreferences.Intake.REFERENCE);

        output(store).zip(List.of(store.snapshot().getFirst().entry()), destination, StagingPreferences.Output.MOVE);

        assertTrue(result().contains("unselected.zip"));
        assertEquals("内容", Files.readString(source));
        assertEquals("已有压缩包", Files.readString(destination));
        assertEquals(2, new StagingStore(() -> data, work).snapshot().size());
    }

    private StagingOutput output(StagingStore store) {
        Logger logger = (Logger) Proxy.newProxyInstance(Logger.class.getClassLoader(), new Class<?>[]{Logger.class},
                (proxy, method, arguments) -> null);
        Context context = (Context) Proxy.newProxyInstance(Context.class.getClassLoader(),
                new Class<?>[]{Context.class}, (proxy, method, arguments) -> switch (method.getName()) {
                    case "ui" -> {
                        ((Runnable) arguments[0]).run();
                        yield null;
                    }
                    case "logger" -> logger;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return new StagingOutput(context, store, work, feedback::add);
    }

    private String result() throws InterruptedException {
        assertNotNull(feedback.poll(5, TimeUnit.SECONDS));
        String result = feedback.poll(5, TimeUnit.SECONDS);
        assertNotNull(result);
        return result;
    }
}
