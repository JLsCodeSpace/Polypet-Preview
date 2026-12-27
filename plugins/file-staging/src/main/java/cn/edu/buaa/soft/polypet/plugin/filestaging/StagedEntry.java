package cn.edu.buaa.soft.polypet.plugin.filestaging;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/** 原路径条目和暂存区自管文件共享稳定 ID；自管文件按 ID 独立存放。 */
record StagedEntry(UUID id, String name, long addedAt, String path) {
    StagedEntry {
        Objects.requireNonNull(id, "暂存条目 ID");
        if (name == null || name.isBlank() || ".".equals(name) || "..".equals(name)
                || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0
                || Path.of(name).getRoot() != null) {
            throw new IllegalArgumentException("暂存条目的显示名无效");
        }
        if (path != null && !Path.of(path).isAbsolute()) {
            throw new IllegalArgumentException("暂存条目需要绝对路径");
        }
    }

    static StagedEntry file(Path source, long addedAt) {
        return fromPath(UUID.randomUUID(), source, addedAt);
    }

    static StagedEntry managed(String name, long addedAt) {
        return new StagedEntry(UUID.randomUUID(), name, addedAt, null);
    }

    boolean isManaged() {
        return path == null;
    }

    Path source(Path directory) {
        if (!isManaged()) {
            return Path.of(path);
        }
        Path named = managedFile(directory);
        Path oldScreenshot = directory.resolve("clips").resolve(id + ".png");
        return Files.notExists(named) && Files.isRegularFile(oldScreenshot) ? oldScreenshot : named;
    }

    Path managedFile(Path directory) {
        return directory.resolve("files").resolve(id.toString()).resolve(name);
    }

    StagedEntry relocate(Path replacement) {
        return fromPath(id, replacement, addedAt);
    }

    private static StagedEntry fromPath(UUID id, Path source, long addedAt) {
        Path absolute = source.toAbsolutePath().normalize();
        return new StagedEntry(id, absolute.getFileName().toString(), addedAt, absolute.toString());
    }
}
