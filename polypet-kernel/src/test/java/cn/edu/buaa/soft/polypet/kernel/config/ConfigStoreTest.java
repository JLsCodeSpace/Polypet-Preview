package cn.edu.buaa.soft.polypet.kernel.config;

import cn.edu.buaa.soft.polypet.kernel.startup.AppPaths;
import com.sun.nio.file.ExtendedOpenOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConfigStoreTest {

    @TempDir
    Path directory;

    @Test
    void createsDefaultConfigOnFirstLoadAndReadsItBack() throws IOException {
        AppPaths paths = new AppPaths(directory.resolve("new-home"));
        ConfigStore store = new ConfigStore(paths);

        ConfigStore.LoadResult created = store.load();

        assertTrue(Files.isRegularFile(paths.configFile()));
        assertTrue(created.brokenBackup().isEmpty());
        var entries = created.config().entries();
        assertEquals(List.of("input-windows", "tray", "plugin-center", "pet-window", "character", "ruan-xiao-miao", "pet-tray"),
                entries.stream().map(AppConfig.Entry::plugin).toList());
        assertEquals("xiaoxin-tray", entries.getLast().id());
        assertFalse(entries.getLast().disabled());
        assertEquals(List.of("xiaoxin-character"), entries.stream()
                .filter(entry -> entry.id().endsWith("-character") && !entry.disabled())
                .map(AppConfig.Entry::id).toList(), "只能默认开启一个角色，否则后启动的会故障");
        assertEquals(created, store.load());
    }

    @Test
    void disablingAnEntryPreservesItsPositionAndPrivateConfig() throws IOException {
        AppPaths paths = new AppPaths(directory);
        ConfigStore store = new ConfigStore(paths);
        Files.writeString(paths.configFile(), """
                {"version":1,"entries":[
                  {"id":"first","plugin":"sample","config":{"label":"士小信","options":[1,true]}},
                  {"id":"second","plugin":"sample"}
                ]}
                """);
        AppConfig original = store.load().config();
        ObjectNode copy = (ObjectNode) original.entries().getFirst().config();
        copy.put("label", "外部修改");
        AppConfig disabled = original.withDisabled("first", true);

        for (int attempt = 0; attempt < 3; attempt++) {
            store.save(disabled);
        }

        AppConfig reloaded = store.load().config();
        assertFalse(original.entries().getFirst().disabled());
        assertEquals(List.of("first", "second"), reloaded.entries().stream().map(AppConfig.Entry::id).toList());
        assertTrue(reloaded.entries().getFirst().disabled());
        assertEquals("士小信", reloaded.entries().getFirst().config().get("label").asString());
        assertEquals(original.entries().getFirst().config(), reloaded.entries().getFirst().config());
        assertNull(reloaded.entries().getLast().config());
        assertEquals(reloaded, reloaded.withDisabled("first", true));
        assertThrows(IllegalArgumentException.class, () -> reloaded.withDisabled("missing", true));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "null",
            "{",
            "{\"version\":1}",
            "{\"version\":1,\"entries\":[]} {}",
            "{\"version\":1,\"entries\":[{\"id\":8,\"plugin\":\"sample\"}]}",
            "{\"version\":1,\"entries\":[{\"id\":\"same\",\"plugin\":\"x\"},{\"id\":\"same\",\"plugin\":\"y\"}]}"
    })
    void recoversCorruptConfigAndPreservesItsOriginalContents(String corrupt) throws IOException {
        AppPaths paths = new AppPaths(directory);
        ConfigStore store = new ConfigStore(paths);
        Files.writeString(paths.configFile(), corrupt);

        ConfigStore.LoadResult recovered = store.load();

        Path backup = recovered.brokenBackup().orElseThrow();
        assertTrue(backup.getFileName().toString().startsWith("polypet.json.broken-"));
        assertEquals(corrupt, Files.readString(backup));
        assertEquals(recovered.config(), store.load().config());
        assertTrue(store.load().brokenBackup().isEmpty());
    }

    @Test
    void rejectsNewerVersionWithoutOverwritingIt() throws IOException {
        AppPaths paths = new AppPaths(directory);
        String futureConfig = """
                {"version":2,"entries":[],"newFeature":true}
                """;
        Files.writeString(paths.configFile(), futureConfig);

        assertThrows(IOException.class, () -> new ConfigStore(paths).load());

        assertEquals(futureConfig, Files.readString(paths.configFile()));
        try (var files = Files.list(directory)) {
            assertEquals(List.of(paths.configFile()), files.toList());
        }
    }

    @Test
    void failedAtomicReplacementLeavesExistingDataAndRemovesTempFile() throws IOException {
        AppPaths paths = new AppPaths(directory);
        Files.createDirectory(paths.configFile());
        Path existingData = Files.writeString(paths.configFile().resolve("keep.txt"), "原数据");
        ConfigStore store = new ConfigStore(paths);

        assertThrows(IOException.class, () -> store.save(new AppConfig(AppConfig.VERSION, List.of())));
        assertThrows(IOException.class, store::load);

        assertEquals("原数据", Files.readString(existingData));
        try (var files = Files.list(directory)) {
            assertEquals(List.of(paths.configFile()), files.toList());
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void lockedConfigKeepsThePreviousReadableSnapshot() throws IOException {
        AppPaths paths = new AppPaths(directory);
        ConfigStore store = new ConfigStore(paths);
        AppConfig original = store.load().config();
        AppConfig updated = original.withDisabled("input", true);

        // 模拟另一个程序允许读取现有配置，但暂时不允许替换该文件。
        try (var locked = FileChannel.open(paths.configFile(), StandardOpenOption.READ, ExtendedOpenOption.NOSHARE_DELETE)) {
            assertThrows(IOException.class, () -> store.save(updated));
            assertEquals(original, store.load().config());
            try (var files = Files.list(directory)) {
                assertEquals(List.of(paths.configFile()), files.toList());
            }
        }

        store.save(updated);
        assertEquals(updated, store.load().config());
    }

    @Test
    void acceptsEmptyEntryList() throws IOException {
        ConfigStore store = new ConfigStore(new AppPaths(directory));
        AppConfig empty = new AppConfig(AppConfig.VERSION, List.of());

        store.save(empty);

        assertEquals(empty, store.load().config());
    }
}
