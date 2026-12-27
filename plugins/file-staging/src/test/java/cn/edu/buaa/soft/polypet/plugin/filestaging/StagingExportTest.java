package cn.edu.buaa.soft.polypet.plugin.filestaging;

import javafx.scene.image.WritableImage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StagingExportTest {
    @TempDir
    Path temporary;
    private final StagingWork work = new StagingWork();
    private final StagingExport export = new StagingExport(work);

    @AfterEach
    void stopWork() {
        work.dispose();
    }

    @Test
    void zipUsesCurrentBytesAndKeepsFilesWithTheSameNameAfterRestart() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path first = Files.writeString(Files.createDirectory(temporary.resolve("a")).resolve("报告.txt"), "旧内容");
        Path second = Files.writeString(Files.createDirectory(temporary.resolve("b")).resolve("报告.txt"), "另一份");
        StagingStore store = new StagingStore(() -> data, work);
        new StagingIntake(store, work, (_, _) -> { }).addFiles(List.of(first, second), 1, StagingPreferences.Intake.REFERENCE);
        Files.writeString(first, "新内容");
        Path destination = temporary.resolve("资料.zip");

        export.zip(entries(data), data, destination, false);

        try (var zip = new ZipFile(destination.toFile())) {
            assertEquals(2, zip.size());
            assertEquals("新内容", contents(zip, "报告.txt"));
            assertEquals("另一份", contents(zip, "报告 (2).txt"));
        }
        assertNoTemporaryFiles();
    }

    @Test
    void zipReservesOriginalNamesAndAvoidsCaseInsensitiveCollisions() throws IOException {
        Path first = Files.writeString(temporary.resolve("report.txt"), "一");
        Path suffix = Files.writeString(temporary.resolve("report (2).txt"), "原本有编号");
        Path second = Files.writeString(Files.createDirectory(temporary.resolve("other")).resolve("Report.TXT"), "二");
        Path destination = temporary.resolve("archive.zip");
        export.zip(List.of(StagedEntry.file(first, 1), StagedEntry.file(second, 2), StagedEntry.file(suffix, 3)),
                temporary, destination, false);

        try (var zip = new ZipFile(destination.toFile())) {
            assertEquals(3, zip.size());
            assertEquals("一", contents(zip, "report.txt"));
            assertEquals("二", contents(zip, "Report (3).TXT"));
            assertEquals("原本有编号", contents(zip, "report (2).txt"));
        }
    }

    @Test
    void storedScreenshotCanBeTakenOutAndZippedWithAPathEntryAfterRestart() throws IOException {
        Path data = Files.createDirectory(temporary.resolve("data"));
        Path report = Files.writeString(temporary.resolve("报告.txt"), "报告");
        StagingStore store = new StagingStore(() -> data, work);
        StagingIntake intake = new StagingIntake(store, work, (_, _) -> { });
        intake.addFiles(List.of(report), 1, StagingPreferences.Intake.REFERENCE);
        WritableImage screenshot = new WritableImage(2, 1);
        screenshot.getPixelWriter().setArgb(0, 0, 0xFFFF0000);
        screenshot.getPixelWriter().setArgb(1, 0, 0x8000FF00);
        intake.addScreenshot(ScreenshotPixels.capture(screenshot), "截图.png", 2);
        List<StagedEntry> entries = entries(data);
        StagedEntry shot = entries.getLast();
        Path copy = temporary.resolve("取出.png");
        Path archive = temporary.resolve("mixed.zip");

        export.take(shot, data, copy, false);
        export.zip(entries, data, archive, false);

        assertEquals(0xFFFF0000, ImageIO.read(copy.toFile()).getRGB(0, 0));
        try (var zip = new ZipFile(archive.toFile());
             var bitmap = zip.getInputStream(zip.getEntry("截图.png"))) {
            assertEquals("报告", contents(zip, "报告.txt"));
            assertEquals(0x8000FF00, ImageIO.read(bitmap).getRGB(1, 0));
        }
        assertTrue(store.remove(shot.id()));
        assertTrue(Files.isRegularFile(shot.source(data)));
        assertTrue(Files.isRegularFile(copy));
    }

    @Test
    void missingSourceAndEmptyListFailBeforePublishingAnArchive() throws IOException {
        Path destination = temporary.resolve("archive.zip");
        StagedEntry missing = StagedEntry.file(temporary.resolve("已移动.pdf"), 1);
        IOException failure = assertThrows(IOException.class,
                () -> export.zip(List.of(missing), temporary, destination, false));
        assertTrue(failure.getMessage().contains("已移动.pdf"));
        assertThrows(IOException.class, () -> export.zip(List.of(), temporary, destination, false));
        assertFalse(Files.exists(destination));
        assertNoTemporaryFiles();
    }

    @Test
    void unsuccessfulMoveLeavesNoPartialZipAndCanBeRetried() throws IOException {
        Path source = Files.writeString(temporary.resolve("report.txt"), "保留来源");
        StagedEntry entry = StagedEntry.file(source, 1);
        Path directory = Files.createDirectory(temporary.resolve("archive.zip"));
        Path sentinel = Files.writeString(directory.resolve("existing.txt"), "保留目标");

        assertThrows(IOException.class, () -> export.zip(List.of(entry), temporary, directory, false));
        assertNoTemporaryFiles();
        assertEquals("保留来源", Files.readString(source));
        assertEquals("保留目标", Files.readString(sentinel));
        Path retry = temporary.resolve("retry.zip");
        export.zip(List.of(entry), temporary, retry, false);
        try (var zip = new ZipFile(retry.toFile())) {
            assertEquals("保留来源", contents(zip, "report.txt"));
        }
    }

    @Test
    void cannotOverwriteAStagedOriginalWithExportOutput() throws IOException {
        Path source = Files.writeString(temporary.resolve("original.txt"), "原件");
        StagedEntry entry = StagedEntry.file(source, 1);
        assertThrows(IOException.class, () -> export.take(entry, temporary, source, false));
        assertThrows(IOException.class, () -> export.zip(List.of(entry), temporary, source, false));
        assertEquals("原件", Files.readString(source));
        assertNoTemporaryFiles();
    }

    @Test
    void takingMultipleFilesKeepsExistingAndSameNamedFiles() throws IOException {
        Path first = Files.writeString(Files.createDirectory(temporary.resolve("a")).resolve("报告.txt"), "一");
        Path second = Files.writeString(Files.createDirectory(temporary.resolve("b")).resolve("报告.txt"), "二");
        Path folder = Files.createDirectory(temporary.resolve("output"));
        Files.writeString(folder.resolve("报告.txt"), "已有文件");

        export.takeMultiple(List.of(StagedEntry.file(first, 1), StagedEntry.file(second, 2)), temporary, folder, false);

        assertEquals("已有文件", Files.readString(folder.resolve("报告.txt")));
        assertEquals("一", Files.readString(folder.resolve("报告 (2).txt")));
        assertEquals("二", Files.readString(folder.resolve("报告 (3).txt")));
    }

    private List<StagedEntry> entries(Path data) throws IOException {
        return new StagingStore(() -> data, work).snapshot().stream().map(StagingRow::entry).toList();
    }

    private void assertNoTemporaryFiles() throws IOException {
        try (var paths = Files.list(temporary)) {
            assertFalse(paths.anyMatch(path -> path.getFileName().toString().startsWith(".polypet-")));
        }
    }

    private static String contents(ZipFile archive, String entry) throws IOException {
        try (var input = archive.getInputStream(archive.getEntry(entry))) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
