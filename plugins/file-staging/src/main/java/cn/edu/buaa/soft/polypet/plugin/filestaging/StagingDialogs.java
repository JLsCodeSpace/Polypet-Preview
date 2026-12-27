package cn.edu.buaa.soft.polypet.plugin.filestaging;

import javafx.scene.control.Dialog;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 打开暂存区的文件选择和确认对话框，停用时关闭由它持有的窗口。 */
final class StagingDialogs {
    private final Stage owner;
    private final StagingSession session;
    private Dialog<?> active;
    private WindowsFileDialog fileDialog;
    private boolean closed;

    StagingDialogs(Stage owner, StagingSession session) {
        this.owner = owner;
        this.session = session;
    }

    void take(List<StagedEntry> selected, String action) {
        if (selected.size() == 1) {
            FileChooser chooser = chooser(action, selected.getFirst().name());
            choose(action, () -> chooser.showSaveDialog(owner), path -> session.take(selected, path));
        } else {
            DirectoryChooser chooser = new DirectoryChooser();
            String title = action + " · " + selected.size() + " 份文件";
            chooser.setTitle(title);
            choose(title, () -> chooser.showDialog(owner), path -> session.take(selected, path));
        }
    }

    void locate(StagedEntry entry) {
        String title = "为 " + entry.name() + " 重新定位";
        FileChooser chooser = chooser(title, entry.name());
        choose(title, () -> chooser.showOpenDialog(owner), path -> session.relocate(entry.id(), path));
    }

    void zip(List<StagedEntry> selected, String action) {
        FileChooser chooser = chooser(action, "资料暂存区.zip");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("ZIP 压缩包", "*.zip"));
        choose(action, () -> chooser.showSaveDialog(owner), path -> session.zip(selected, path));
    }

    void settings() {
        if (canOpen() && !session.settingsPending()) {
            show(new StagingSettingsDialog(owner, session.preferences()), session::savePreferences);
        }
    }

    void remove(StagedEntry entry) {
        if (!canOpen()) {
            return;
        }
        if (!entry.isManaged()) {
            session.remove(entry);
        } else {
            show(StagingRecoveryDialog.confirmDelete(owner, entry.name()), result -> {
                if (result == StagingRecoveryDialog.DELETE) {
                    session.remove(entry);
                }
            });
        }
    }

    void recovery(List<StagedEntry> entries) {
        if (!canOpen()) {
            return;
        }
        if (entries.isEmpty()) {
            session.panelFeedback("没有可恢复的文件");
        } else {
            show(new StagingRecoveryDialog(owner, entries), session::restore);
        }
    }

    void close() {
        closed = true;
        if (fileDialog != null) {
            fileDialog.close();
        }
        if (active != null) {
            active.setOnHidden(null);
            active.close();
            active = null;
        }
    }

    private boolean canOpen() {
        return !closed && active == null && fileDialog == null;
    }

    private void choose(String title, Supplier<File> open, Consumer<Path> accepted) {
        if (!canOpen()) {
            return;
        }
        var dialog = new WindowsFileDialog(owner.getTitle(), title);
        fileDialog = dialog;
        File chosen;
        try {
            chosen = dialog.show(open);
        } catch (RuntimeException failure) {
            session.fail("打开文件选择窗口", failure);
            return;
        } finally {
            fileDialog = null;
        }
        if (!closed && chosen != null) {
            accepted.accept(chosen.toPath());
        }
    }

    private <T> void show(Dialog<T> dialog, Consumer<T> accepted) {
        // 默认的应用级模态会把控制中心和其他插件的窗口一起锁住。
        dialog.initModality(Modality.WINDOW_MODAL);
        var pane = dialog.getDialogPane();
        pane.getStyleClass().add("staging-dialog");
        active = dialog;
        dialog.setOnHidden(event -> {
            active = null;
            T result = dialog.getResult();
            if (result != null) {
                try {
                    accepted.accept(result);
                } catch (RuntimeException failure) {
                    session.fail("处理暂存区对话框", failure);
                }
            }
        });
        dialog.show();
    }

    private static FileChooser chooser(String title, String filename) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.setInitialFileName(filename);
        return chooser;
    }
}
