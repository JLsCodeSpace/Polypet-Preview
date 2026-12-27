package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Logger;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 把桌宠位置保存在条目数据目录下的 {@value #FILE_NAME} 中。
 *
 * <p>位置记忆不影响桌宠的基本功能，所以读写失败（目录无法创建、文件损坏、没有写权限）都只记一条警告：
 * 读不出来就用默认位置，写不进去就等下次再写。写入先写临时文件再原子替换，中途断电也不会留下半个文件。
 */
final class PlacementStore {

    /** 位置文件名。 */
    static final String FILE_NAME = "placement.json";

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .build();

    private final Supplier<Path> directory;
    private final Logger log;

    /**
     * @param directory 数据目录，用到时才取（通常是 {@code ctx::dataDir}），取不到时只记警告
     * @param log       记录读写失败
     */
    PlacementStore(Supplier<Path> directory, Logger log) {
        this.directory = Objects.requireNonNull(directory, "数据目录");
        this.log = Objects.requireNonNull(log, "日志");
    }

    /** 读出上次保存的位置；从没保存过或文件无法使用时返回空。 */
    Optional<Placement> load() {
        try {
            Placement placement = JSON.readValue(Files.readAllBytes(file()), Placement.class);
            if (placement == null) {
                throw new IOException("位置文件内容为空");
            }
            return Optional.of(placement);
        } catch (NoSuchFileException firstRun) {
            return Optional.empty();
        } catch (IOException | UncheckedIOException | JacksonException unusable) {
            log.warn("桌宠位置无法读取，使用默认位置", unusable);
            return Optional.empty();
        }
    }

    /** 保存位置；失败时只记警告。 */
    void save(Placement placement) {
        Objects.requireNonNull(placement, "位置");
        try {
            Path file = file();
            Path temporary = Files.createTempFile(file.getParent(), FILE_NAME, ".tmp");
            try {
                Files.write(temporary, JSON.writeValueAsBytes(placement));
                try {
                    Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException | UncheckedIOException | JacksonException failure) {
            log.warn("无法保存桌宠位置", failure);
        }
    }

    private Path file() {
        return directory.get().resolve(FILE_NAME);
    }
}
