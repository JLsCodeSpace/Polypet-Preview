package cn.edu.buaa.soft.polypet.plugin.filestaging;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;

/** 在清单队列归并移动结果，保证外部原件可从恢复列表找回。 */
final class StagingRecovery {
    private final StagingStore store;
    private final StagingWork work;
    private final StagingFiles files;
    private final BiConsumer<String, Throwable> error;

    StagingRecovery(StagingStore store, StagingWork work, BiConsumer<String, Throwable> error) {
        this.store = store;
        this.work = work;
        this.files = new StagingFiles(work);
        this.error = error;
    }

    MoveResult finishOutputMove(Map<StagedEntry, OutputMove> moves) throws IOException {
        for (PublishedFile destination : moves.values().stream().map(OutputMove::destination).distinct().toList()) {
            destination.verify(work);
        }
        Set<Path> otherSources = store.otherSources(moves.keySet());
        Map<Path, Path> sourceKeys = new HashMap<>();
        for (OutputMove move : moves.values()) {
            work.checkActive();
            sourceKeys.computeIfAbsent(move.original().path(), StagingFiles::sourceKey);
        }
        Set<StagedEntry> completed = new HashSet<>();
        List<StagedEntry> archived = new ArrayList<>();
        Map<Path, String> failures = new LinkedHashMap<>();
        Set<Path> checkedPaths = new HashSet<>();
        for (StagedEntry entry : store.entries()) {
            OutputMove move = moves.get(entry);
            if (move == null) {
                continue;
            }
            Path source = sourceKeys.get(move.original().path());
            if (checkedPaths.add(source)) {
                String failure = recover(entry, move, otherSources.contains(source), archived);
                if (failure != null) {
                    failures.put(source, "「" + entry.name() + "」原件仍在 · " + failure);
                }
            }
            if (!failures.containsKey(source)) {
                completed.add(entry);
            }
        }
        return forgetMoved(completed, List.copyOf(failures.values()), archived);
    }

    private String recover(StagedEntry entry, OutputMove move, boolean referenced, List<StagedEntry> archived)
            throws IOException {
        if (!entry.isManaged() && referenced) {
            return "还有未选中的条目引用原路径";
        }
        try {
            work.checkActive();
            move.destination().verifyPresent();
            move.original().requireUnchanged();
            if (entry.isManaged()) {
                archived.add(entry);
            } else {
                recoverOriginal(entry, move);
            }
            return null;
        } catch (IOException | SecurityException failure) {
            work.checkActive();
            error.accept("移动导出后处理「" + entry.name() + "」的原件失败", failure);
            return Objects.toString(failure.getMessage(), "无法核对或清理原件");
        }
    }

    private void recoverOriginal(StagedEntry entry, OutputMove move) throws IOException {
        StagedEntry backup = StagedEntry.managed(entry.name(), entry.addedAt());
        Path target = backup.managedFile(store.directory());
        Files.createDirectories(target.getParent());
        List<StagedEntry> previous = store.recoveryEntries();
        List<StagedEntry> recovery = new ArrayList<>(previous);
        recovery.add(backup);
        // 先登记再搬移，原件在移动成功后始终有一条可恢复记录。
        store.save(store.entries(), recovery);
        try {
            files.moveToRecovery(move.original(), target, move.destination()::verifyPresent);
        } catch (IOException | SecurityException failure) {
            if (Files.notExists(target, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    store.save(store.entries(), previous);
                    Files.deleteIfExists(target.getParent());
                } catch (IOException | SecurityException cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }

    MoveResult finishDragMove(List<StagingRow> sent) throws IOException {
        Set<StagedEntry> current = new HashSet<>(store.entries());
        Set<StagedEntry> completed = new HashSet<>();
        List<String> retained = new ArrayList<>();
        for (StagingRow row : sent) {
            work.checkActive();
            if (!current.contains(row.entry())) {
                continue;
            }
            Path source = row.source();
            if (Files.isDirectory(source.getParent()) && Files.notExists(source, LinkOption.NOFOLLOW_LINKS)) {
                completed.add(row.entry());
            } else {
                retained.add("「" + row.entry().name() + "」");
            }
        }
        return forgetMoved(completed, List.copyOf(retained), List.of());
    }

    private MoveResult forgetMoved(Set<StagedEntry> completed, List<String> retained, List<StagedEntry> archived)
            throws IOException {
        if (!completed.isEmpty()) {
            List<StagedEntry> recovery = new ArrayList<>(store.recoveryEntries());
            recovery.addAll(archived);
            store.save(store.entries().stream().filter(entry -> !completed.contains(entry)).toList(), recovery);
        }
        return new MoveResult(completed.size(), retained);
    }

    record MoveResult(int count, List<String> retained) {
    }

    record OutputMove(StagingFiles.Original original, PublishedFile destination) {
    }
}
