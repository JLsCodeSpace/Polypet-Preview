package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.overlay.Notice;
import javafx.scene.input.TransferMode;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** 一次插件启用的交互及后台任务。普通界面更新都通过所属上下文调度。 */
final class StagingSession {
    private static final String SETTINGS_WAIT = "暂存设置正在处理，请稍后重试";

    private final Context ctx;
    private final Pet pet;
    private final StagingWork work = new StagingWork();
    private final StagingStore store;
    private final StagingIntake intake;
    private final StagingOutput output;
    private final StagingSettings settings;
    private final StagingFeedback feedback = new StagingFeedback();

    private StagingPanel panel;
    private List<StagingRow> rows = List.of();
    private boolean refreshing;

    StagingSession(Context ctx, Pet pet) {
        this.ctx = ctx;
        this.pet = pet;
        this.store = new StagingStore(ctx::dataDir, work);
        this.intake = new StagingIntake(store, work, ctx.logger()::error);
        this.output = new StagingOutput(ctx, store, work, this::outputChanged);
        this.settings = new StagingSettings(ctx, store, work, this::settingsChanged);
    }

    void start() {
        ctx.ui(() -> feedback.attach(ctx, this::openPanel));
        settings.load();
        edit("读取暂存清单", () -> publishRows(store.snapshot()));
    }

    void stop() {
        work.dispose();
    }

    void openPanel() {
        if (panel == null) {
            panel = new StagingPanel(ctx, this);
            panel.render(rows);
            panel.feedback(feedback.detail());
            panel.exporting(output.busy());
        }
        panel.show();
        refresh();
    }

    void closePanel() {
        if (panel != null) {
            panel.close();
            panel = null;
        }
    }

    boolean dropFiles(List<Path> paths) {
        return settingsReady() && addFiles(paths, true, preferences().drop());
    }

    private boolean addFiles(List<Path> paths, boolean animate, StagingPreferences.Intake mode) {
        if (paths.isEmpty() || !work.active()) {
            return false;
        }
        long addedAt = System.currentTimeMillis();
        ctx.ui(() -> announce("正在加入 " + paths.size() + " 份文件…", "正在加入…"));
        return edit("加入暂存区", () -> {
            StagingIntake.AddResult result = intake.addFiles(paths, addedAt, mode);
            List<StagingRow> snapshot = mode == StagingPreferences.Intake.MOVE ? store.refresh() : store.snapshot();
            int failures = result.rejected().size();
            String action = switch (mode) {
                case REFERENCE -> "已加入暂存区";
                case COPY -> "已复制到暂存区";
                case MOVE -> "已存入暂存区";
            };
            String detail = action + " " + result.count() + " 份";
            if (failures > 0) {
                detail += "，" + failures + " 份加入失败\n" + String.join("\n", result.rejected());
            }
            if (!result.retained().isEmpty()) {
                detail += "\n" + String.join("\n", result.retained());
            }
            String shortMessage = action + " · " + snapshot.size() + " 份";
            boolean partial = failures > 0 || !result.retained().isEmpty();
            if (partial) {
                shortMessage = "暂存 " + snapshot.size() + " 份 · 部分未完成";
            }
            boolean swallow = animate && result.count() > 0;
            publishResult(snapshot, detail, shortMessage, swallow, partial ? Notice.Level.WARNING : Notice.Level.SUCCESS);
        });
    }

    void pasteFiles(List<Path> paths) {
        if (settingsReady()) {
            addFiles(paths, false, preferences().paste());
        }
    }

    boolean saveScreenshot(ScreenshotPixels pixels, String name, long addedAt, Runnable completed) {
        announce("正在保存粘贴的截图…", "正在加入…");
        return edit("保存截图", () -> {
            try {
                intake.addScreenshot(pixels, name, addedAt);
                publishResult(store.snapshot(), "已加入暂存区 1 份截图", "已暂存截图", false);
            } finally {
                ctx.ui(completed);
            }
        });
    }

    void refresh() {
        if (!refreshing) {
            refreshing = edit("检查文件状态", () -> {
                try {
                    publishRows(store.refresh());
                } finally {
                    ctx.ui(() -> refreshing = false);
                }
            });
        }
    }

    void relocate(UUID id, Path replacement) {
        edit("重新定位", () -> {
            store.relocate(id, replacement);
            publishResult(store.snapshot(), "已重新定位「" + replacement.getFileName() + "」", null, false);
        });
    }

    void remove(StagedEntry entry) {
        String action = entry.isManaged() ? "删除" : "移除";
        edit(action + "「" + entry.name() + "」", () -> {
            boolean recoverable = store.remove(entry.id());
            String message = "已" + action + "「" + entry.name() + "」";
            if (recoverable) {
                message += "，可在「恢复」找回";
            }
            publishResult(store.snapshot(), message, null, false);
        });
    }

    void openRecovery() {
        edit("读取可恢复的文件", () -> {
            List<StagedEntry> recoverable = store.recoverable();
            ctx.ui(() -> {
                if (panel != null && !output.busy()) {
                    panel.showRecovery(recoverable);
                }
            });
        });
    }

    void restore(UUID id) {
        edit("恢复暂存文件", () -> {
            StagedEntry restored = store.restore(id);
            publishResult(store.refresh(), "已恢复「" + restored.name() + "」", null, false);
        });
    }

    void take(List<StagedEntry> selected, Path destination) {
        if (settingsReady()) {
            output.take(selected, destination, preferences().take());
        }
    }

    void zip(List<StagedEntry> selected, Path destination) {
        if (settingsReady()) {
            output.zip(selected, destination, preferences().zip());
        }
    }

    boolean canDrag() {
        return work.active() && !settings.pending() && !output.busy();
    }

    boolean prepareFiles(List<StagingRow> requested, boolean move, Consumer<StagingFileSelection> ready) {
        return edit("检查所选文件", () -> {
            StagingFileSelection selection = store.prepareFiles(requested, move);
            List<StagingRow> snapshot = store.snapshot();
            ctx.ui(() -> {
                updateRows(snapshot);
                ready.accept(selection);
            });
        });
    }

    void finishDrag(List<StagingRow> sent, int fileCount, StagingPreferences.Output mode, TransferMode completed) {
        output.finishDrag(sent, fileCount, mode, completed);
    }

    StagingPreferences preferences() {
        return settings.current();
    }

    boolean settingsPending() {
        return settings.pending();
    }

    void savePreferences(StagingPreferences updated) {
        settings.save(updated);
    }

    private boolean settingsReady() {
        if (settings.pending()) {
            announce(SETTINGS_WAIT, "暂存设置处理中");
            return false;
        }
        return work.active();
    }

    private void settingsChanged(String message) {
        if (panel != null) {
            panel.preferencesChanged();
        }
        if (!message.isEmpty() || feedback.detail().equals(SETTINGS_WAIT)) {
            announce(message, null);
        }
    }

    void panelFeedback(String message) {
        announce(message, null);
    }

    private void outputChanged(String message) {
        if (panel != null) {
            panel.exporting(output.busy());
        }
        announce(message, null);
        if (!output.busy()) {
            refresh();
        }
    }

    private boolean edit(String action, EditTask task) {
        return work.edit(() -> {
            try {
                work.checkActive();
                task.run();
            } catch (IOException | RuntimeException failure) {
                fail(action, failure);
            }
        });
    }

    void fail(String action, Exception failure) {
        if (work.active()) {
            ctx.logger().error(action + "失败", failure);
            ctx.ui(() -> announce(problem(action, failure), "暂存操作失败", Notice.Level.ERROR));
        }
    }

    private static String problem(String action, Exception failure) {
        String reason = failure.getMessage();
        return action + "失败" + (reason == null || reason.isBlank() ? "" : "\n" + reason);
    }

    private void publishRows(List<StagingRow> snapshot) {
        ctx.ui(() -> updateRows(snapshot));
    }

    private void publishResult(List<StagingRow> snapshot, String detail, String shortMessage, boolean animate) {
        publishResult(snapshot, detail, shortMessage, animate, Notice.Level.SUCCESS);
    }

    private void publishResult(List<StagingRow> snapshot, String detail, String shortMessage,
                               boolean animate, Notice.Level level) {
        ctx.ui(() -> {
            updateRows(snapshot);
            announce(detail, shortMessage, level);
            if (animate) {
                try {
                    pet.play("swallow");
                } catch (IllegalArgumentException missingAction) {
                    // 角色包可省略吞咽动作，加入提示和件数在这时就是反馈。
                }
            }
        });
    }

    private void updateRows(List<StagingRow> snapshot) {
        rows = snapshot;
        if (panel != null) {
            panel.render(snapshot);
        }
        feedback.count(snapshot.size());
    }

    private void announce(String detail, String shortMessage) {
        announce(detail, shortMessage, Notice.Level.INFO);
    }

    private void announce(String detail, String shortMessage, Notice.Level level) {
        feedback.show(detail, shortMessage, level);
        if (panel != null) {
            panel.feedback(detail);
        }
    }

    @FunctionalInterface
    private interface EditTask {
        void run() throws IOException;
    }
}
