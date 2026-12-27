package cn.edu.buaa.soft.polypet.kernel.config;

import cn.edu.buaa.soft.polypet.kernel.startup.AppPaths;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * 应用配置的持久化入口，集中处理首次生成、原子保存与损坏恢复。
 *
 * <p>单一职责：配置模型处理内容约束，存储类处理文件。调用方负责显示恢复提示。
 */
public final class ConfigStore {

    private final Path file;
    private final String defaultsResource;

    /** 注入应用数据目录，使测试和开发实例可使用各自的数据。 */
    public ConfigStore(AppPaths paths) {
        this(paths, "default-polypet.json");
    }

    /** 为宿主指定独立的内置默认配置，如开发演示使用的条目。 */
    public ConfigStore(AppPaths paths, String defaultsResource) {
        file = paths.configFile();
        this.defaultsResource = Objects.requireNonNull(defaultsResource, "默认配置资源");
    }

    /**
     * 读取应用配置。缺失时创建默认配置，损坏时保留副本并恢复默认。
     *
     * @throws IOException 读写失败或遇到尚不支持的配置版本
     */
    public LoadResult load() throws IOException {
        byte[] contents;
        try {
            contents = Files.readAllBytes(file);
        } catch (NoSuchFileException missing) {
            AppConfig defaults = readDefaults();
            save(defaults);
            return new LoadResult(defaults, Optional.empty());
        }

        JsonNode document;
        try {
            document = ConfigJson.MAPPER.readTree(contents);
        } catch (JacksonException malformed) {
            return recover(contents);
        }
        JsonNode version = document.path("version");
        if (version.isIntegralNumber() && version.bigIntegerValue().signum() > 0
                && (!version.canConvertToInt() || version.asInt() != AppConfig.VERSION)) {
            // 较新版本保留在原位，避免用户用旧版启动时覆盖可用数据。
            throw new IOException("不支持的 polypet.json 版本：" + version);
        }
        try {
            AppConfig config = ConfigJson.MAPPER.treeToValue(document, AppConfig.class);
            if (config != null) {
                return new LoadResult(config, Optional.empty());
            }
        } catch (JacksonException invalid) {
            return recover(contents);
        }
        return recover(contents);
    }

    /**
     * 保存完整快照。先在同一个目录写好临时文件，再原子替换正式配置。
     *
     * @throws IOException 序列化、写入或原子替换失败
     */
    public void save(AppConfig config) throws IOException {
        Objects.requireNonNull(config, "配置不能为 null");
        byte[] serialized;
        try {
            serialized = ConfigJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsBytes(config);
        } catch (JacksonException failure) {
            throw new IOException("无法序列化 polypet.json", failure);
        }

        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "polypet-", ".tmp");
        try {
            Files.write(temporary, serialized);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException failure) {
            removeIncomplete(temporary, failure);
            throw failure;
        }
    }

    private LoadResult recover(byte[] contents) throws IOException {
        AppConfig defaults = readDefaults();
        String prefix = "polypet.json.broken-" + Instant.now().toEpochMilli() + "-";
        Path backup = Files.createTempFile(file.getParent(), prefix, "");
        try {
            Files.write(backup, contents);
        } catch (IOException | RuntimeException failure) {
            removeIncomplete(backup, failure);
            throw failure;
        }
        save(defaults);
        return new LoadResult(defaults, Optional.of(backup));
    }

    private AppConfig readDefaults() throws IOException {
        try (InputStream input = ConfigStore.class.getResourceAsStream(defaultsResource)) {
            if (input == null) {
                throw new IOException("缺少内置默认配置");
            }
            AppConfig config = ConfigJson.MAPPER.readValue(input.readAllBytes(), AppConfig.class);
            if (config == null) {
                throw new IOException("内置默认配置为空");
            }
            return config;
        } catch (JacksonException failure) {
            throw new IOException("内置默认配置无效", failure);
        }
    }

    private static void removeIncomplete(Path temporary, Throwable failure) {
        try {
            Files.deleteIfExists(temporary);
        } catch (IOException | RuntimeException cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
    }

    /**
     * 读取后的配置快照。损坏恢复时带备份路径，启动层可据此告知用户。
     */
    public record LoadResult(AppConfig config, Optional<Path> brokenBackup) {
    }
}
