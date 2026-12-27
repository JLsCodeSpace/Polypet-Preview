package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import javafx.scene.input.TransferMode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** 在输出队列写文件，完成后才在清单队列归并移动结果。 */
final class StagingOutput {
    private final Context ctx;
    private final StagingStore store;
    private final StagingWork work;
    private final StagingExport export;
    private final StagingRecovery recovery;
    private final Consumer<String> onChange;
    private boolean busy;

    StagingOutput(Context ctx, StagingStore store, StagingWork work, Consumer<String> onChange) {
        this.ctx = ctx;
        this.store = store;
        this.work = work;
        this.export = new StagingExport(work);
        this.recovery = new StagingRecovery(store, work, ctx.logger()::error);
        this.onChange = onChange;
    }

    boolean busy() {
        return busy;
    }

    void take(List<StagedEntry> selected, Path destination, StagingPreferences.Output mode) {
        start("取出 " + selected.size() + " 份文件", selected, destination, mode, false);
    }

    void zip(List<StagedEntry> selected, Path destination, StagingPreferences.Output mode) {
        start("导出 ZIP", selected, destination, mode, true);
    }

    void finishDrag(List<StagingRow> sent, int fileCount, StagingPreferences.Output mode, TransferMode completed) {
        if (!work.active()) {
            return;
        }
        if (mode == StagingPreferences.Output.COPY) {
            onChange.accept(completed == TransferMode.COPY ? "已拖出复制 " + fileCount + " 份" : "已取消拖出");
            return;
        }
        if (completed != TransferMode.MOVE) {
            onChange.accept(completed == null ? "已取消拖出，条目已保留" : "系统未确认移动，条目已保留");
            return;
        }
        busy = true;
        onChange.accept("正在核对拖出结果…");
        work.edit(() -> {
            try {
                StagingRecovery.MoveResult result = recovery.finishDragMove(sent);
                if (result.count() > 0) {
                    done("已拖出移动 " + result.count() + " 份" + retained(result));
                } else {
                    done("拖出目标未移动来源，条目已保留");
                }
            } catch (IOException | RuntimeException failure) {
                fail("核对拖出结果", failure);
            }
        });
    }

    private void start(String action, List<StagedEntry> selected, Path destination, StagingPreferences.Output mode,
                       boolean zip) {
        if (busy || selected.isEmpty() || !work.active()) {
            return;
        }
        busy = true;
        onChange.accept("正在" + action + "…");
        work.edit(() -> {
            try {
                List<StagedEntry> all = store.snapshot().stream().map(StagingRow::entry).toList();
                List<StagedEntry> entries = currentSelection(selected, all);
                Path directory = store.directory();
                work.export(() -> write(action, entries, all, directory, destination, mode, zip));
            } catch (IOException | RuntimeException failure) {
                fail(action, failure);
            }
        });
    }

    private void write(String action, List<StagedEntry> entries, List<StagedEntry> all, Path directory,
                       Path destination, StagingPreferences.Output mode, boolean zip) {
        try {
            work.checkActive();
            StagingFiles.requireOutsideData(destination, directory);
            boolean batch = !zip && entries.size() > 1;
            if (!batch) {
                protectOtherEntries(all, directory, destination);
            }
            boolean moving = mode == StagingPreferences.Output.MOVE;
            Map<StagedEntry, StagingFiles.Original> originals = moving
                    ? inspectOriginals(entries, directory) : Map.of();
            List<PublishedFile> published;
            if (zip) {
                published = export.zip(entries, directory, destination, moving);
            } else if (batch) {
                published = export.takeMultiple(entries, directory, destination, moving);
            } else {
                published = export.take(entries.getFirst(), directory, destination, moving);
            }
            String message = action + "完成 · " + destination.getFileName();
            if (!moving) {
                done(message);
            } else {
                Map<StagedEntry, StagingRecovery.OutputMove> moves = new LinkedHashMap<>();
                for (int index = 0; index < entries.size(); index++) {
                    StagedEntry entry = entries.get(index);
                    moves.put(entry, new StagingRecovery.OutputMove(originals.get(entry), published.get(zip ? 0 : index)));
                }
                work.edit(() -> finishMove(action, message, moves));
            }
        } catch (IOException | RuntimeException failure) {
            fail(action, failure);
        }
    }

    private void finishMove(String action, String output, Map<StagedEntry, StagingRecovery.OutputMove> moves) {
        try {
            StagingRecovery.MoveResult result = recovery.finishOutputMove(moves);
            String restore = result.count() > 0 ? "，可在「恢复」找回" : "";
            done(output + " · 移走 " + result.count() + " 份" + restore + retained(result));
        } catch (IOException | RuntimeException failure) {
            fail(action + "的移动清理", failure);
        }
    }

    private Map<StagedEntry, StagingFiles.Original> inspectOriginals(List<StagedEntry> entries, Path directory)
            throws IOException {
        Map<StagedEntry, StagingFiles.Original> result = new HashMap<>();
        for (StagedEntry entry : entries) {
            work.checkActive();
            Path source = entry.source(directory);
            try {
                if (!entry.isManaged()) {
                    StagingFiles.requireOutsideData(source, directory);
                }
                result.put(entry, StagingFiles.Original.inspect(source));
            } catch (IOException failure) {
                throw new IOException("无法移动「" + entry.name() + "」 · " + failure.getMessage(), failure);
            }
        }
        return result;
    }

    private void protectOtherEntries(List<StagedEntry> entries, Path directory, Path destination) throws IOException {
        if (!Files.exists(destination)) {
            return;
        }
        for (StagedEntry entry : entries) {
            work.checkActive();
            Path source = entry.source(directory);
            if (isSameDestination(source, destination)) {
                throw new IOException("目标位置是「" + entry.name() + "」的来源，请选择其他位置");
            }
        }
    }

    private static boolean isSameDestination(Path source, Path destination) throws IOException {
        try {
            return source.equals(destination) || (Files.isReadable(source) && Files.isSameFile(source, destination));
        } catch (NoSuchFileException gone) {
            return false;
        }
    }

    private static List<StagedEntry> currentSelection(List<StagedEntry> selected, List<StagedEntry> all)
            throws IOException {
        Map<UUID, StagedEntry> byId = new HashMap<>();
        all.forEach(entry -> byId.put(entry.id(), entry));
        List<StagedEntry> result = new ArrayList<>(selected.size());
        for (StagedEntry request : selected) {
            StagedEntry entry = byId.get(request.id());
            if (entry == null) {
                throw new IOException("「" + request.name() + "」已移除");
            }
            if (!entry.equals(request)) {
                throw new IOException("「" + request.name() + "」的来源已变化，请重新选择");
            }
            result.add(entry);
        }
        return result;
    }

    private static String retained(StagingRecovery.MoveResult result) {
        return result.retained().isEmpty() ? "" : "\n以下条目已保留\n" + String.join("\n", result.retained());
    }

    private void fail(String action, Exception failure) {
        if (work.active()) {
            ctx.logger().error(action + "失败", failure);
            String reason = failure.getMessage();
            done(action + "失败" + (reason == null || reason.isBlank() ? "" : "\n" + reason));
        }
    }

    private void done(String message) {
        ctx.ui(() -> {
            busy = false;
            onChange.accept(message);
        });
    }
}
