package cn.edu.buaa.soft.polypet.plugin.filestaging;

import javafx.scene.image.Image;
import javafx.scene.input.Clipboard;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Supplier;

/** 经面板触发的系统剪贴板交互，在 JavaFX 线程读取或写入。 */
final class StagingClipboard {
    private static final DateTimeFormatter SCREENSHOT_TIME = DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss")
            .withZone(ZoneId.systemDefault());
    private final StagingSession session;
    private boolean savingScreenshot;

    StagingClipboard(StagingSession session) {
        this.session = session;
    }

    void copy(List<StagingRow> rows) {
        if (rows.isEmpty()) {
            session.panelFeedback("请先选中要复制的文件");
            return;
        }
        session.panelFeedback("正在检查要复制的文件…");
        session.prepareFiles(rows, false, this::writeFiles);
    }

    private void writeFiles(StagingFileSelection selected) {
        try {
            if (!selected.unavailable().isEmpty()) {
                session.panelFeedback("以下文件暂时无法复制\n" + String.join("\n", selected.unavailable()));
                return;
            }
            if (!Clipboard.getSystemClipboard().setContent(selected.content())) {
                throw new IOException("系统剪贴板未接受文件列表");
            }
            session.panelFeedback("已复制 " + selected.files().size() + " 份文件，可在资源管理器按 Ctrl+V 粘贴");
        } catch (IOException | RuntimeException failure) {
            session.fail("复制到剪贴板", failure);
        }
    }

    void paste() {
        try {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            List<File> files = clipboard.hasFiles() ? clipboard.getFiles() : List.of();
            if (!files.isEmpty()) {
                session.pasteFiles(files.stream().map(File::toPath).toList());
            } else if (clipboard.hasImage()) {
                pasteImage(clipboard::getImage);
            } else {
                session.panelFeedback("剪贴板里没有文件或图片");
            }
        } catch (IOException | RuntimeException failure) {
            session.fail("读取剪贴板", failure);
        }
    }

    void pasteImage(Supplier<Image> snapshot) throws IOException {
        if (savingScreenshot) {
            session.panelFeedback("正在保存上一张截图，请稍后再粘贴");
            return;
        }
        ScreenshotPixels pixels = ScreenshotPixels.capture(snapshot.get());
        long addedAt = System.currentTimeMillis();
        String name = "截图-" + SCREENSHOT_TIME.format(Instant.ofEpochMilli(addedAt)) + ".png";
        savingScreenshot = session.saveScreenshot(pixels, name, addedAt, () -> savingScreenshot = false);
    }
}
