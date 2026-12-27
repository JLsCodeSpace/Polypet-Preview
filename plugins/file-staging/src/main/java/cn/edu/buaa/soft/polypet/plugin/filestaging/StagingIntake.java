package cn.edu.buaa.soft.polypet.plugin.filestaging;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/** 加入阶段先提交自管文件和清单，移动模式最后处理来源。 */
final class StagingIntake {
    private final StagingStore store;
    private final StagingWork work;
    private final StagingFiles files;
    private final BiConsumer<String, Throwable> error;

    StagingIntake(StagingStore store, StagingWork work, BiConsumer<String, Throwable> error) {
        this.store = store;
        this.work = work;
        this.files = new StagingFiles(work);
        this.error = error;
    }

    AddResult addFiles(List<Path> paths, long time, StagingPreferences.Intake mode) throws IOException {
        List<StagedEntry> batch = new ArrayList<>();
        List<String> rejected = new ArrayList<>();
        Map<Path, Move> originals = new LinkedHashMap<>();
        Path directory = store.directory();
        try {
            for (Path incoming : paths) {
                work.checkActive();
                Path path = incoming.toAbsolutePath().normalize();
                FileStatus status = FileStatus.inspect(path);
                if (status != FileStatus.READY) {
                    rejected.add(named(path) + status.label());
                    continue;
                }
                try {
                    if (mode == StagingPreferences.Intake.REFERENCE) {
                        batch.add(StagedEntry.file(path, time));
                    } else {
                        StagingFiles.Original original = null;
                        if (mode == StagingPreferences.Intake.MOVE) {
                            StagingFiles.requireOutsideData(path, directory);
                            original = StagingFiles.Original.inspect(path);
                        }
                        StagedEntry entry = StagedEntry.managed(path.getFileName().toString(), time);
                        Path copy = writeManaged(entry, destination -> files.copyFile(path, destination,
                                mode == StagingPreferences.Intake.MOVE));
                        batch.add(entry);
                        if (original != null) {
                            originals.putIfAbsent(path, new Move(original, copy));
                        }
                    }
                } catch (IOException | SecurityException failure) {
                    work.checkActive();
                    error.accept("加入" + named(path) + "失败", failure);
                    rejected.add(named(path) + "加入失败 · " + failure.getMessage());
                }
            }
            store.append(batch);
        } catch (IOException | RuntimeException failure) {
            batch.stream().filter(StagedEntry::isManaged).forEach(entry -> discard(entry.managedFile(directory), failure));
            throw failure;
        }
        List<String> retained = new ArrayList<>();
        Set<Path> referenced = originals.isEmpty() ? Set.of() : store.otherSources(batch);
        for (Move move : originals.values()) {
            work.checkActive();
            Path source = move.original().path();
            if (referenced.contains(StagingFiles.sourceKey(source))) {
                retained.add(named(source) + "原件仍在 · 仍有暂存条目引用原路径");
                continue;
            }
            try {
                move.original().finishCopy(move.copy(), work, () -> { });
            } catch (IOException | SecurityException failure) {
                work.checkActive();
                error.accept("移动入库后清理" + named(source) + "失败", failure);
                retained.add(named(source) + "原件仍在 · " + failure.getMessage());
            }
        }
        return new AddResult(batch.size(), List.copyOf(rejected), List.copyOf(retained));
    }

    void addScreenshot(ScreenshotPixels pixels, String name, long time) throws IOException {
        StagedEntry entry = StagedEntry.managed(name, time);
        Path path = writeManaged(entry, destination -> work.write(destination, file -> pixels.writePng(file, work)));
        try {
            store.append(List.of(entry));
        } catch (IOException | RuntimeException failure) {
            discard(path, failure);
            throw failure;
        }
    }

    private Path writeManaged(StagedEntry entry, StagingWork.FileWriter writer) throws IOException {
        Path path = entry.managedFile(store.directory());
        try {
            Files.createDirectories(path.getParent());
            writer.write(path);
            return path;
        } catch (IOException | RuntimeException failure) {
            discard(path, failure);
            throw failure;
        }
    }

    private static void discard(Path path, Exception failure) {
        try {
            StagingFiles.discardCopy(path);
            Files.deleteIfExists(path.getParent());
        } catch (IOException | RuntimeException cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    private static String named(Path path) {
        Path name = path.getFileName();
        return "「" + (name == null ? path : name) + "」";
    }

    record AddResult(int count, List<String> rejected, List<String> retained) {
    }

    private record Move(StagingFiles.Original original, Path copy) {
    }
}
