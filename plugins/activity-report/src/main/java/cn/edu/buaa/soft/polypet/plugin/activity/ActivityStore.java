package cn.edu.buaa.soft.polypet.plugin.activity;

import cn.edu.buaa.soft.polypet.api.service.study.ActivityQueryService.Data;
import java.io.IOException;
import java.nio.file.*;
import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;

/** 隔离日报快照的文件格式与原子替换，损坏文件不能当作首次启动。 */
final class ActivityStore {
    private final Path file;
    private final JsonMapper mapper = new JsonMapper();

    ActivityStore(Path directory) {
        file = directory.resolve("activity.json");
    }

    Optional<Data> load() throws IOException {
        if (Files.notExists(file)) return Optional.empty();
        try (var input = Files.newInputStream(file)) {
            return Optional.of(mapper.readValue(input, Data.class));
        } catch (RuntimeException e) {
            throw new IOException("日报数据无法解析，请备份并检查 activity.json", e);
        }
    }

    void save(Data data) throws IOException {
        Path tmp = Files.createTempFile(file.getParent(), "activity-", ".tmp");
        try {
            mapper.writeValue(tmp.toFile(), data);
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
