package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import cn.edu.buaa.soft.polypet.api.Logger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PackageMemoryTest {

    @TempDir
    private Path directory;

    private final Warnings log = new Warnings();

    @Test
    void remembersEachPackageAcrossRestarts() throws IOException {
        var memory = open();
        assertEquals(List.of(), memory.recall("character"));

        memory.remember("character", List.of("xiaoxin-character"));
        memory.remember("focus", List.of("focus-core", "focus-pet"));
        memory.remember("character", List.of("ruanxiaomiao-character"));

        assertEquals(List.of("ruanxiaomiao-character"), open().recall("character"));
        assertEquals(List.of("focus-core", "focus-pet"), open().recall("focus"));
        try (var files = Files.list(directory)) {
            assertEquals(List.of(PackageMemory.FILE_NAME), files.map(file -> file.getFileName().toString()).toList());
        }
        assertEquals(List.of(), log.messages);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{", "{} {}", "{\"character\": 3}"})
    void unusableFileIsReportedAndThenReplaced(String content) throws IOException {
        Files.writeString(file(), content);
        var memory = open();
        assertEquals(List.of(), memory.recall("character"));
        assertEquals(1, log.messages.size());

        memory.remember("character", List.of("xiaoxin-character"));
        assertEquals(List.of("xiaoxin-character"), open().recall("character"));
        assertEquals(1, log.messages.size());
    }

    @Test
    void damagedItemsDoNotAffectTheOthers() throws IOException {
        Files.writeString(file(), "{\"character\": null, \"focus\": [\"focus-core\", null]}");

        assertEquals(List.of(), open().recall("character"));
        assertEquals(List.of("focus-core"), open().recall("focus"));
    }

    @Test
    void failedWriteKeepsTheMemoryAndIsRetriedNextTime() throws IOException {
        Path blocked = directory.resolve("blocked");
        var memory = new PackageMemory(() -> {
            try {
                return Files.createDirectories(blocked);
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        }, log);
        Files.delete(blocked);
        Files.writeString(blocked, "占用目录名");

        memory.remember("character", List.of("xiaoxin-character"));
        assertEquals(List.of("xiaoxin-character"), memory.recall("character"));
        assertEquals(1, log.messages.size());

        Files.delete(blocked);
        memory.remember("character", List.of("xiaoxin-character"));
        assertEquals(List.of("xiaoxin-character"), new PackageMemory(() -> blocked, log).recall("character"));
        assertEquals(1, log.messages.size());
    }

    @Test
    void unchangedStateIsNotWrittenAgain() throws IOException {
        var memory = open();
        memory.remember("character", List.of("xiaoxin-character"));
        Files.delete(file());

        memory.remember("character", List.of("xiaoxin-character"));
        assertFalse(Files.exists(file()));
    }

    private PackageMemory open() {
        return new PackageMemory(() -> directory, log);
    }

    private Path file() {
        return directory.resolve(PackageMemory.FILE_NAME);
    }

    /** 只收集警告；记录功能不应写出其他级别的日志。 */
    private static final class Warnings implements Logger {
        private final List<String> messages = new ArrayList<>();

        @Override
        public void info(String message) {
            throw new AssertionError(message);
        }

        @Override
        public void warn(String message) {
            messages.add(message);
        }

        @Override
        public void warn(String message, Throwable error) {
            messages.add(message);
        }

        @Override
        public void error(String message, Throwable error) {
            throw new AssertionError(message, error);
        }
    }
}
