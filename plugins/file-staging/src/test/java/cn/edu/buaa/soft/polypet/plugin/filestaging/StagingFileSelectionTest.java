package cn.edu.buaa.soft.polypet.plugin.filestaging;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StagingFileSelectionTest {
    @TempDir
    Path temporary;
    private final StagingWork work = new StagingWork();

    @AfterEach
    void stop() {
        work.dispose();
    }

    @Test
    void clipboardUsesFilePathsInSelectionOrderAndIncludesManagedScreenshots() {
        Path report = temporary.resolve("报告.txt");
        StagedEntry screenshot = StagedEntry.managed("截图.png", 1);
        Path png = screenshot.managedFile(temporary);
        StagingFileSelection selected = StagingFileSelection.capture(List.of(
                new StagingRow(StagedEntry.file(report, 1), FileStatus.READY, report, true),
                new StagingRow(screenshot, FileStatus.READY, png, true),
                new StagingRow(StagedEntry.file(report, 2), FileStatus.READY, report, true)), false, Set.of());

        assertTrue(selected.unavailable().isEmpty());
        assertEquals(List.of(report.toFile(), png.toFile()), selected.content().getFiles());
    }

    @Test
    void aMissingSourceBlocksTheGestureAndReportsTheSpecificRow() {
        Path present = temporary.resolve("报告.txt");
        Path missing = temporary.resolve("附件.pdf");
        StagingFileSelection selected = StagingFileSelection.capture(List.of(
                new StagingRow(StagedEntry.file(present, 1), FileStatus.READY, present, true),
                new StagingRow(StagedEntry.file(missing, 2), FileStatus.MISSING, missing, false)), false, Set.of());

        assertTrue(selected.files().isEmpty());
        assertEquals(List.of("「附件.pdf」路径失效"), selected.unavailable());
        assertTrue(StagingFileSelection.capture(List.of(), false, Set.of()).files().isEmpty());
    }

    @Test
    void filesProtectedFromMoveAreStillEligibleForCopy() {
        Path source = temporary.resolve("settings.json");
        StagingRow row = new StagingRow(StagedEntry.file(source, 1), FileStatus.READY, source, false);

        assertEquals(List.of(source.toFile()), StagingFileSelection.capture(List.of(row), false, Set.of()).files());
        assertEquals(List.of("「settings.json」可以复制，无法移动"),
                StagingFileSelection.capture(List.of(row), true, Set.of()).unavailable());
    }

    @Test
    void preparingClipboardOrDragDetectsAFileDeletedSinceThePanelRefreshed() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("早先可用.txt"), "资料");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);
        List<StagingRow> shown = store.refresh();
        assertEquals(FileStatus.READY, shown.getFirst().status());
        Files.delete(source);

        for (boolean move : new boolean[]{false, true}) {
            StagingFileSelection prepared = store.prepareFiles(shown, move);
            assertTrue(prepared.files().isEmpty());
            assertEquals(List.of("「早先可用.txt」路径失效"), prepared.unavailable());
        }
        assertEquals(FileStatus.MISSING, store.snapshot().getFirst().status());
    }

    @Test
    void nativeMoveRequiresSelectingAllReferencesToTheSource() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path source = Files.writeString(temporary.resolve("资料.txt"), "共同原件");
        StagingStore store = new StagingStore(() -> data, work);
        var intake = new StagingIntake(store, work, (_, _) -> { });
        intake.addFiles(List.of(source), 1, StagingPreferences.Intake.REFERENCE);
        intake.addFiles(List.of(source), 2, StagingPreferences.Intake.REFERENCE);
        List<StagingRow> shown = store.refresh();
        List<StagingRow> one = List.of(shown.getFirst());

        assertEquals(List.of("「资料.txt」仍有未选中的条目引用原路径"), store.prepareFiles(one, true).unavailable());
        assertEquals(List.of(source.toFile()), store.prepareFiles(shown, true).files());
        assertEquals(List.of(source.toFile()), store.prepareFiles(one, false).files());
    }
}
