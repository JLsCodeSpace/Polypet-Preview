package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.Logger;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * 记住每个插件包关闭前开着哪些条目，整体开关再打开时据此恢复，例如恢复原来的桌宠形象。
 * 保存在控制中心数据目录下的 {@value #FILE_NAME} 中，重启后仍然有效。
 *
 * <p>记录只影响恢复哪些条目，不影响启停本身，所以读写失败都只记一条警告。写入先写临时文件再原子替换。
 * 创建之后只在 JavaFX 线程上使用。
 */
final class PackageMemory {

    /** 记录文件名，内容为「包 id → 条目 id 列表」。 */
    static final String FILE_NAME = "package-memory.json";

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    private final Supplier<Path> directory;
    private final Logger log;
    private final Map<String, List<String>> remembered;
    private boolean unsaved;

    /**
     * @param directory 数据目录，用到时才取（通常是 {@code ctx::dataDir}），取不到时只记警告
     * @param log       记录读写失败
     */
    PackageMemory(Supplier<Path> directory, Logger log) {
        this.directory = Objects.requireNonNull(directory, "数据目录");
        this.log = Objects.requireNonNull(log, "日志");
        this.remembered = load();
    }

    /** 这个包上次关闭前开着的条目 id；没有记录时为空。 */
    List<String> recall(String packageId) {
        return remembered.getOrDefault(packageId, List.of());
    }

    /** 记下这个包现在开着的条目 id；与已保存的相同时不再写盘。 */
    void remember(String packageId, List<String> entryIds) {
        List<String> current = List.copyOf(entryIds);
        unsaved |= !current.equals(remembered.put(packageId, current));
        if (unsaved) {
            save();
        }
    }

    private Map<String, List<String>> load() {
        Map<String, List<String>> result = new TreeMap<>();
        try {
            Map<String, List<String>> stored = JSON.readValue(Files.readAllBytes(file()), new TypeReference<>() { });
            if (stored == null) {
                throw new IOException("记录文件内容为空");
            }
            // 手工改坏的单项按没有记录处理，其余仍然可用。
            stored.forEach((packageId, ids) -> {
                if (ids != null) {
                    result.put(packageId, ids.stream().filter(Objects::nonNull).toList());
                }
            });
        } catch (NoSuchFileException firstRun) {
            // 还没有关闭过任何插件包。
        } catch (IOException | UncheckedIOException | JacksonException unusable) {
            log.warn("无法读取上次开启的组件，整体开启时使用默认组件", unusable);
        }
        return result;
    }

    private void save() {
        try {
            Path file = file();
            Path temporary = Files.createTempFile(file.getParent(), FILE_NAME, ".tmp");
            try {
                Files.write(temporary, JSON.writeValueAsBytes(remembered));
                try {
                    Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
            unsaved = false;
        } catch (IOException | UncheckedIOException | JacksonException failure) {
            log.warn("无法保存当前开启的组件，重启后整体开启时可能恢复不了", failure);
        }
    }

    private Path file() {
        return directory.get().resolve(FILE_NAME);
    }
}
