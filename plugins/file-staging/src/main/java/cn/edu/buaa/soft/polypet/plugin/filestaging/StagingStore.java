package cn.edu.buaa.soft.polypet.plugin.filestaging;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** 只在清单线程使用。保存成功后才替换内存中的清单，状态检查结果仅存在内存。 */
final class StagingStore {
    private static final String FILE_NAME = "entries.json";
    private static final String SETTINGS_FILE = "settings.json";
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .build();

    private final Supplier<Path> dataDirectory;
    private final StagingWork work;
    private final Map<UUID, StagingRow> checked = new HashMap<>();
    private StagingManifest manifest;

    StagingStore(Supplier<Path> dataDirectory, StagingWork work) {
        this.dataDirectory = dataDirectory;
        this.work = work;
    }

    Path directory() {
        return dataDirectory.get();
    }

    StagingPreferences loadPreferences() throws IOException {
        try {
            return Objects.requireNonNull(JSON.readValue(Files.readAllBytes(directory().resolve(SETTINGS_FILE)),
                    StagingPreferences.class), "暂存设置为空");
        } catch (NoSuchFileException firstRun) {
            return StagingPreferences.DEFAULT;
        }
    }

    void savePreferences(StagingPreferences preferences) throws IOException {
        work.write(directory().resolve(SETTINGS_FILE),
                temporary -> Files.write(temporary, JSON.writeValueAsBytes(preferences)));
    }

    void append(List<StagedEntry> added) throws IOException {
        if (added.isEmpty()) {
            return;
        }
        List<StagedEntry> updated = new ArrayList<>(entries());
        updated.addAll(added);
        Path directory = directory();
        List<StagingRow> rows = added.stream().map(entry -> row(entry, FileStatus.READY,
                entry.isManaged() ? entry.managedFile(directory) : entry.source(directory), directory)).toList();
        save(updated);
        rows.forEach(row -> checked.put(row.entry().id(), row));
    }

    void relocate(UUID id, Path replacement) throws IOException {
        List<StagedEntry> updated = new ArrayList<>(entries());
        int index = indexOf(id, updated);
        StagedEntry entry = updated.get(index);
        Path directory = directory();
        if (entry.isManaged() && FileStatus.inspect(entry.source(directory)) != FileStatus.MISSING) {
            throw new IOException("暂存区内的文件只能在路径失效后重新定位");
        }
        FileStatus status = FileStatus.inspect(replacement);
        if (status != FileStatus.READY) {
            throw new IOException("所选文件" + status.label());
        }
        StagedEntry relocated = entry.relocate(replacement);
        updated.set(index, relocated);
        StagingRow checkedRow = row(relocated, FileStatus.READY, relocated.source(directory), directory);
        save(updated);
        checked.put(id, checkedRow);
    }

    boolean remove(UUID id) throws IOException {
        List<StagedEntry> updated = new ArrayList<>(entries());
        StagedEntry removed = updated.remove(indexOf(id, updated));
        List<StagedEntry> recovery = new ArrayList<>(manifest.recovery());
        boolean recoverable = removed.isManaged() && !Files.notExists(removed.source(directory()), LinkOption.NOFOLLOW_LINKS);
        if (recoverable) {
            recovery.add(removed);
        }
        save(updated, recovery);
        return recoverable;
    }

    List<StagedEntry> recoverable() throws IOException {
        Path directory = directory();
        return manifest().recovery().stream()
                .filter(entry -> !Files.notExists(entry.source(directory), LinkOption.NOFOLLOW_LINKS))
                .toList();
    }

    StagedEntry restore(UUID id) throws IOException {
        List<StagedEntry> recovery = new ArrayList<>(manifest().recovery());
        StagedEntry restored = recovery.remove(indexOf(id, recovery));
        FileStatus status = FileStatus.inspect(restored.source(directory()));
        if (status != FileStatus.READY) {
            throw new IOException("暂存文件" + status.label());
        }
        List<StagedEntry> updated = new ArrayList<>(entries());
        updated.add(restored);
        save(updated, recovery);
        return restored;
    }

    List<StagingRow> refresh() throws IOException {
        Path directory = directory();
        for (StagedEntry entry : entries()) {
            work.checkActive();
            inspect(entry, directory);
        }
        return snapshot();
    }

    StagingFileSelection prepareFiles(List<StagingRow> requested, boolean move) throws IOException {
        var entries = new HashSet<>(entries());
        Set<Path> otherSources = move ? otherSources(requested.stream().map(StagingRow::entry).toList()) : Set.of();
        var shared = new HashSet<UUID>();
        var verified = new ArrayList<StagingRow>();
        Path directory = directory();
        for (StagingRow row : requested) {
            work.checkActive();
            StagedEntry entry = row.entry();
            if (!entries.contains(entry)) {
                verified.add(new StagingRow(entry, FileStatus.MISSING, row.source(), false));
                continue;
            }
            StagingRow current = inspect(entry, directory);
            verified.add(current);
            if (move && otherSources.contains(StagingFiles.sourceKey(current.source()))) {
                shared.add(entry.id());
            }
        }
        return StagingFileSelection.capture(verified, move, shared);
    }

    private StagingRow inspect(StagedEntry entry, Path directory) {
        Path source = entry.source(directory);
        StagingRow current = row(entry, FileStatus.inspect(source), source, directory);
        checked.put(entry.id(), current);
        return current;
    }

    List<StagingRow> snapshot() throws IOException {
        Path directory = directory();
        return entries().stream().map(entry -> {
            StagingRow row = checked.get(entry.id());
            return row == null ? new StagingRow(entry, FileStatus.UNCHECKED, entry.source(directory), false) : row;
        }).toList();
    }

    Set<Path> otherSources(Collection<StagedEntry> selection) throws IOException {
        var selected = new HashSet<>(selection);
        var sources = new HashSet<Path>();
        Path directory = directory();
        for (StagedEntry entry : entries()) {
            work.checkActive();
            if (!entry.isManaged() && !selected.contains(entry)) {
                sources.add(StagingFiles.sourceKey(entry.source(directory)));
            }
        }
        return sources;
    }

    private StagingRow row(StagedEntry entry, FileStatus status, Path source, Path directory) {
        boolean movable = status == FileStatus.READY;
        if (movable && !entry.isManaged()) {
            try {
                StagingFiles.requireOutsideData(source, directory);
                StagingFiles.regularAttributes(source);
            } catch (IOException | SecurityException notMovable) {
                movable = false;
            }
        }
        return new StagingRow(entry, status, source, movable);
    }

    private void prepareLegacyScreenshots(List<StagedEntry> loaded, Path directory) throws IOException {
        for (StagedEntry entry : loaded) {
            work.checkActive();
            if (!entry.isManaged()) {
                continue;
            }
            Path named = entry.managedFile(directory);
            Path source = entry.source(directory);
            if (!named.equals(source)) {
                try {
                    Files.createDirectories(named.getParent());
                    work.moveAtomic(source, named);
                } catch (IOException | SecurityException failure) {
                    work.checkActive();
                    // 旧位置仍可用于取出和打包，下一次启动再尝试使用显示名。
                }
            }
        }
    }

    List<StagedEntry> entries() throws IOException {
        return manifest().entries();
    }

    List<StagedEntry> recoveryEntries() throws IOException {
        return manifest().recovery();
    }

    private StagingManifest manifest() throws IOException {
        if (manifest == null) {
            Path directory = directory();
            try {
                StagingManifest loaded = StagingManifest.read(directory.resolve(FILE_NAME), JSON);
                if (loaded == null) {
                    throw new IOException("暂存清单内容为空");
                }
                prepareLegacyScreenshots(loaded.entries(), directory);
                prepareLegacyScreenshots(loaded.recovery(), directory);
                manifest = loaded;
            } catch (NoSuchFileException firstRun) {
                manifest = new StagingManifest(List.of(), List.of());
            } catch (JacksonException invalid) {
                throw new IOException("暂存清单损坏或版本无法读取，请保留 " + FILE_NAME, invalid);
            }
        }
        return manifest;
    }

    private void save(List<StagedEntry> updated) throws IOException {
        save(updated, manifest().recovery());
    }

    void save(List<StagedEntry> updated, List<StagedEntry> recovery) throws IOException {
        StagingManifest next = new StagingManifest(updated, recovery);
        work.write(directory().resolve(FILE_NAME),
                temporary -> Files.write(temporary, JSON.writeValueAsBytes(next)));
        manifest = next;
        checked.keySet().retainAll(updated.stream().map(StagedEntry::id).collect(Collectors.toSet()));
    }

    private static int indexOf(UUID id, List<StagedEntry> list) throws IOException {
        for (int index = 0; index < list.size(); index++) {
            if (list.get(index).id().equals(id)) {
                return index;
            }
        }
        throw new IOException("该条目已移除");
    }

}
