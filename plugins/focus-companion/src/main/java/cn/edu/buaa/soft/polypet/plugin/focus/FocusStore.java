package cn.edu.buaa.soft.polypet.plugin.focus;

import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.State;
import java.io.IOException;
import java.nio.file.*;
import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;

/** 隔离专注快照的文件格式与原子替换，损坏文件不能当作首次启动。 */
final class FocusStore {
    private final Path file;
    private final JsonMapper mapper = new JsonMapper();

    FocusStore(Path directory) {
        file = directory.resolve("focus.json");
    }

    Optional<State> load() throws IOException {
        if (Files.notExists(file)) return Optional.empty();
        try (var input = Files.newInputStream(file)) {
            return Optional.of(mapper.readValue(input, State.class));
        } catch (RuntimeException e) {
            throw new IOException("专注数据无法解析，请备份并检查 focus.json", e);
        }
    }

    void save(State data) throws IOException {
        Path tmp = Files.createTempFile(file.getParent(), "focus-", ".tmp");
        try {
            mapper.writeValue(tmp.toFile(), data);
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
