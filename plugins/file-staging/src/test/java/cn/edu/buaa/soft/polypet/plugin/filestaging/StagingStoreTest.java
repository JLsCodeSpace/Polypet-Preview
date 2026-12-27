package cn.edu.buaa.soft.polypet.plugin.filestaging;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.UserDefinedFileAttributeView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class StagingStoreTest {
    @TempDir
    Path temporary;
    private final StagingWork work = new StagingWork();
    private final List<Throwable> errors = new ArrayList<>();

    @AfterEach
    void stopWork() {
        work.dispose();
    }

    @Test
    void addsOnlyMetadataAndReportsRejectedItemsInTheSameDrop() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path large = temporary.resolve("大文件.bin");
        try (FileChannel input = FileChannel.open(large, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            input.position(64L * 1024 * 1024 - 1);
            input.write(ByteBuffer.wrap(new byte[]{42}));
        }
        StagingStore store = new StagingStore(() -> data, work);
        StagingIntake intake = intake(store);
        assertEquals(0, intake.addFiles(List.of(), 1, StagingPreferences.DEFAULT.drop()).count());
        assertFalse(Files.exists(data.resolve("entries.json")));

        StagingIntake.AddResult result = intake.addFiles(List.of(large, data, temporary.resolve("缺失.txt")),
                42, StagingPreferences.DEFAULT.drop());

        assertEquals(1, result.count());
        assertEquals(List.of("「data」不是普通文件", "「缺失.txt」路径失效"), result.rejected());
        try (var files = Files.list(data)) {
            assertEquals(List.of("entries.json"), files.map(Path::getFileName).map(Path::toString).toList());
        }
        assertTrue(Files.size(data.resolve("entries.json")) < 1024);
        StagedEntry entry = new StagingStore(() -> data, work).refresh().getFirst().entry();
        assertEquals(large, entry.source(data));
        assertEquals("大文件.bin", entry.name());
        assertEquals(42, entry.addedAt());
    }

    @Test
    void movedPathCanBeRelocatedWithoutChangingIdOrDeletingTheSource() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path original = Files.writeString(temporary.resolve("原报告.txt"), "报告内容");
        StagingStore first = new StagingStore(() -> data, work);
        intake(first).addFiles(List.of(original), 1234, StagingPreferences.Intake.REFERENCE);
        StagedEntry previous = first.snapshot().getFirst().entry();

        Path moved = Files.move(original, temporary.resolve("新报告.txt"));
        StagingStore reopened = new StagingStore(() -> data, work);
        assertEquals(FileStatus.MISSING, reopened.refresh().getFirst().status());
        assertThrows(IOException.class, () -> reopened.relocate(previous.id(), data));
        reopened.relocate(previous.id(), moved);
        StagingRow row = new StagingStore(() -> data, work).refresh().getFirst();
        assertEquals(FileStatus.READY, row.status());
        assertEquals(previous.id(), row.entry().id());
        assertEquals(previous.addedAt(), row.entry().addedAt());
        assertEquals("新报告.txt", row.entry().name());
        assertEquals(moved, row.entry().source(data));

        assertFalse(reopened.remove(row.entry().id()));
        assertTrue(reopened.recoverable().isEmpty());
        assertTrue(new StagingStore(() -> data, work).snapshot().isEmpty());
        assertEquals("报告内容", Files.readString(moved));
    }

    @Test
    void corruptIndexIsPreservedWhenAdditionIsRetried() throws IOException {
        Path source = Files.writeString(temporary.resolve("report.txt"), "content");
        Path index = Files.writeString(temporary.resolve("entries.json"), "{");
        StagingStore store = new StagingStore(() -> temporary, work);
        StagingIntake intake = intake(store);
        assertThrows(IOException.class, () -> intake.addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE));
        assertEquals("{", Files.readString(index));
        Files.writeString(index, "{\"version\":1,\"entries\":[]}");
        assertEquals(1, intake.addFiles(List.of(source), 2, StagingPreferences.Intake.REFERENCE).count());
    }

    @Test
    void copyAndMoveIntakeStoreNamedIndependentFilesAcrossRestart() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path copied = Files.writeString(Files.createDirectory(temporary.resolve("a")).resolve("同名.txt"), "甲");
        Path moved = Files.writeString(Files.createDirectory(temporary.resolve("b")).resolve("同名.txt"), "乙");
        StagingStore store = new StagingStore(() -> data, work);
        StagingIntake intake = intake(store);
        assertEquals(1, intake.addFiles(List.of(copied), 10, StagingPreferences.Intake.COPY).count());
        assertEquals(1, intake.addFiles(List.of(moved), 20, StagingPreferences.Intake.MOVE).count());
        Files.writeString(copied, "原件新版本");
        assertFalse(Files.exists(moved));

        StagingStore reopened = new StagingStore(() -> data, work);
        List<StagingRow> rows = reopened.refresh();
        assertEquals(List.of("甲", "乙"),
                List.of(Files.readString(rows.getFirst().source()), Files.readString(rows.getLast().source())));
        assertEquals("同名.txt", rows.getFirst().source().getFileName().toString());
        assertEquals("同名.txt", rows.getLast().source().getFileName().toString());
        assertTrue(reopened.remove(rows.getFirst().entry().id()));
        assertTrue(Files.exists(rows.getFirst().source()));
        assertEquals("原件新版本", Files.readString(copied));
    }

    @Test
    void removingTheOnlyManagedCopyCanBeUndoneAfterRestart() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path original = Files.writeString(temporary.resolve("original.txt"), "仅剩这一份");
        StagingStore store = new StagingStore(() -> data, work);
        intake(store).addFiles(List.of(original), 1, StagingPreferences.Intake.MOVE);
        StagedEntry entry = store.snapshot().getFirst().entry();
        assertFalse(Files.exists(original));
        assertTrue(store.remove(entry.id()));

        StagingStore reopened = new StagingStore(() -> data, work);
        assertTrue(reopened.snapshot().isEmpty());
        assertEquals(List.of(entry), reopened.recoverable());
        assertEquals(entry, reopened.restore(entry.id()));
        assertTrue(reopened.recoverable().isEmpty());
        assertEquals(entry, reopened.refresh().getFirst().entry());
        assertEquals("仅剩这一份", Files.readString(entry.source(data)));
        assertThrows(IOException.class, () -> reopened.restore(entry.id()));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void movingIntoStagingPreservesModificationTimeAndAlternateStream() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path original = Files.writeString(temporary.resolve("original.txt"), "文件内容");
        assumeTrue(Files.getFileStore(original).supportsFileAttributeView(UserDefinedFileAttributeView.class));
        byte[] extra = new byte[]{1, 2, 3, 4};
        Files.getFileAttributeView(original, UserDefinedFileAttributeView.class)
                .write("extra", ByteBuffer.wrap(extra));
        Files.setLastModifiedTime(original, FileTime.fromMillis(946684800000L));
        FileTime modified = Files.getLastModifiedTime(original);
        StagingStore store = new StagingStore(() -> data, work);

        StagingIntake.AddResult result = intake(store)
                .addFiles(List.of(original), 1, StagingPreferences.Intake.MOVE);

        assertEquals(1, result.count(), result.rejected().toString());
        assertTrue(result.retained().isEmpty(), result.retained().toString());
        assertFalse(Files.exists(original));
        Path staged = store.snapshot().getFirst().source();
        assertEquals("文件内容", Files.readString(staged));
        assertEquals(modified, Files.getLastModifiedTime(staged));
        var attribute = Files.getFileAttributeView(staged, UserDefinedFileAttributeView.class);
        ByteBuffer bytes = ByteBuffer.allocate(extra.length);
        assertEquals(extra.length, attribute.read("extra", bytes));
        assertArrayEquals(extra, bytes.array());
    }

    @Test
    void moveIntakeKeepsOriginalWhenTheManifestCannotBeSaved() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Files.writeString(data.resolve("entries.json"), "{");
        Path source = Files.writeString(temporary.resolve("original.txt"), "资料");
        StagingIntake intake = intake(new StagingStore(() -> data, work));
        assertThrows(IOException.class, () -> intake.addFiles(List.of(source), 1, StagingPreferences.Intake.MOVE));
        assertEquals("资料", Files.readString(source));
        try (var files = Files.list(data.resolve("files"))) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void moveIntakeKeepsNewContentsWrittenAfterCopyWithTheSameSizeAndTime() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("report.txt"), "旧版");
        FileTime modified = Files.getLastModifiedTime(source);
        var directoryCalls = new AtomicInteger();
        StagingStore store = new StagingStore(() -> {
            if (directoryCalls.incrementAndGet() == 3) {
                try (var paths = Files.walk(data.resolve("files"))) {
                    assertEquals("旧版", Files.readString(paths.filter(Files::isRegularFile).findFirst().orElseThrow()));
                    Files.writeString(source, "新版");
                    Files.setLastModifiedTime(source, modified);
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }
            return data;
        }, work);

        StagingIntake.AddResult result = intake(store).addFiles(List.of(source), 1, StagingPreferences.Intake.MOVE);

        assertEquals("新版", Files.readString(source));
        assertEquals("旧版", Files.readString(store.refresh().getFirst().source()));
        assertEquals(1, result.count());
        assertTrue(result.retained().getFirst().contains("发生变化"));
        assertEquals(1, errors.size());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void verifiedMoveDeniesWritesToTheOriginalBetweenComparisonAndCommit() throws IOException {
        Path source = Files.writeString(temporary.resolve("report.txt"), "已复制内容");
        Path copy = Files.copy(source, temporary.resolve("copy.txt"));
        var original = StagingFiles.Original.inspect(source);

        original.finishCopy(copy, work, () -> assertThrows(IOException.class, () -> Files.writeString(source, "竞态写入")));

        assertFalse(Files.exists(source));
        assertEquals("已复制内容", Files.readString(copy));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void copyThenRemoveKeepsTheDestinationAvailableThroughTheCommit() throws IOException {
        Path source = Files.writeString(temporary.resolve("source.txt"), "资料");
        Path copy = Files.copy(source, temporary.resolve("copy.txt"), StandardCopyOption.COPY_ATTRIBUTES);
        var original = StagingFiles.Original.inspect(source);

        WindowsFileMove.removeAfterCopy(original, copy, work, () ->
                assertThrows(IOException.class, () -> Files.move(copy, temporary.resolve("replaced.txt"))));

        assertFalse(Files.exists(source));
        assertEquals("资料", Files.readString(copy));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void copyThenRemoveRollsBackDeletionWhenAnAlternateStreamWasAdded() throws IOException {
        Path source = Files.writeString(temporary.resolve("source.txt"), "资料");
        assumeTrue(StagingFiles.supportsStreams(source));
        Path copy = Files.copy(source, temporary.resolve("copy.txt"), StandardCopyOption.COPY_ATTRIBUTES);
        var original = StagingFiles.Original.inspect(source);
        var streams = Files.getFileAttributeView(source, UserDefinedFileAttributeView.class);
        var extra = new byte[]{4, 3, 2, 1};
        FileTime modified = Files.getLastModifiedTime(source);

        IOException rejected = assertThrows(IOException.class, () -> WindowsFileMove.removeAfterCopy(original, copy,
                work, () -> {
                    streams.write("new-stream", ByteBuffer.wrap(extra));
                    Files.setLastModifiedTime(source, modified);
                }));

        assertTrue(rejected.getMessage().contains("附加数据流"), rejected.getMessage());
        assertEquals("资料", Files.readString(source));
        var saved = ByteBuffer.allocate(extra.length);
        assertEquals(extra.length, streams.read("new-stream", saved));
        assertArrayEquals(extra, saved.array());
    }

    @Test
    void moveIntakeKeepsTheSourceOfAnExistingReference() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("report.txt"), "资料");
        StagingStore store = new StagingStore(() -> data, work);
        var intake = intake(store);
        intake.addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);

        StagingIntake.AddResult result = intake.addFiles(List.of(source), 2, StagingPreferences.Intake.MOVE);

        assertTrue(result.retained().getFirst().contains("引用原路径"));
        assertEquals("资料", Files.readString(source));
        assertEquals(List.of(FileStatus.READY, FileStatus.READY), store.refresh().stream().map(StagingRow::status).toList());
    }

    @Test
    void oldScreenshotsBecomeDraggableUnderTheirDisplayName() throws IOException {
        UUID id = UUID.randomUUID();
        Path clips = Files.createDirectory(temporary.resolve("clips"));
        Path old = Files.writeString(clips.resolve(id + ".png"), "截图内容");
        Files.writeString(temporary.resolve("entries.json"), """
                {"version":1,"entries":[{"id":"%s","name":"截图.png","addedAt":12,"path":null}]}
                """.formatted(id));
        StagingRow row = new StagingStore(() -> temporary, work).refresh().getFirst();
        assertEquals(id, row.entry().id());
        assertEquals(FileStatus.READY, row.status());
        assertEquals("截图.png", row.source().getFileName().toString());
        assertEquals("截图内容", Files.readString(row.source()));
        assertFalse(Files.exists(old));
    }

    @Test
    void independentPreferencesArePersistedWithSafeDefaults() throws IOException {
        StagingStore store = new StagingStore(() -> temporary, work);
        assertEquals(StagingPreferences.DEFAULT, store.loadPreferences());
        assertEquals(StagingPreferences.Intake.REFERENCE, store.loadPreferences().drop());
        assertEquals(StagingPreferences.Output.COPY, store.loadPreferences().drag());
        var configured = new StagingPreferences(StagingPreferences.Intake.COPY, StagingPreferences.Intake.MOVE,
                StagingPreferences.Output.MOVE, StagingPreferences.Output.COPY, StagingPreferences.Output.MOVE);
        store.savePreferences(configured);
        assertEquals(configured, new StagingStore(() -> temporary, work).loadPreferences());
    }

    @Test
    void dragMoveOnlyRemovesRowsWithSourcesThatActuallyMoved() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path moved = Files.writeString(temporary.resolve("moved.txt"), "甲");
        Path stayed = Files.writeString(temporary.resolve("stayed.txt"), "乙");
        StagingStore store = new StagingStore(() -> data, work);
        intake(store).addFiles(List.of(moved, stayed), 1, StagingPreferences.Intake.REFERENCE);
        List<StagingRow> selected = store.refresh();
        assertEquals(0, recovery(store).finishDragMove(selected).count());
        assertEquals(2, store.snapshot().size());

        Path target = Files.move(moved, temporary.resolve("target.txt"));
        StagingRecovery.MoveResult result = recovery(store).finishDragMove(selected);
        assertEquals(1, result.count());
        assertEquals(List.of("「stayed.txt」"), result.retained());
        assertEquals("甲", Files.readString(target));
        assertEquals("乙", Files.readString(stayed));
        assertEquals(stayed, new StagingStore(() -> data, work).snapshot().getFirst().source());
    }

    @Test
    void moveCleanupRetainsAnOriginalThatChangedAfterItWasRead() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("report.txt"), "初版");
        StagingStore store = new StagingStore(() -> data, work);
        intake(store).addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);
        StagedEntry entry = store.snapshot().getFirst().entry();
        StagingFiles.Original original = StagingFiles.Original.inspect(source);
        PublishedFile target = work.publish(temporary.resolve("copy.txt"), true, true,
                path -> Files.writeString(path, "初版")).orElseThrow();
        Files.writeString(source, "已经写入更新的内容");

        StagingRecovery.MoveResult result = recovery(store).finishOutputMove(Map.of(entry, new StagingRecovery.OutputMove(original, target)));
        assertEquals(0, result.count());
        assertTrue(result.retained().getFirst().contains("发生变化"));
        assertEquals(1, errors.size());
        assertEquals("已经写入更新的内容", Files.readString(source));
        assertEquals(1, store.snapshot().size());
    }

    private StagingIntake intake(StagingStore store) {
        return new StagingIntake(store, work, (_, failure) -> errors.add(failure));
    }

    private StagingRecovery recovery(StagingStore store) {
        return new StagingRecovery(store, work, (_, failure) -> errors.add(failure));
    }
}
