package cn.edu.buaa.soft.polypet.plugin.filestaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StagingWorkTest {
    @TempDir
    Path temporary;

    @Test
    void interruptedWorkCannotReplaceAnExistingResult() throws Exception {
        Path destination = Files.writeString(temporary.resolve("已有.zip"), "原来的导出");
        var writing = new CountDownLatch(1);
        var block = new CountDownLatch(1);
        var completed = new CompletableFuture<Exception>();
        var work = new StagingWork();
        try {
            assertTrue(work.export(() -> {
                try {
                    work.write(destination, partial -> {
                        Files.writeString(partial, "未完成的导出");
                        writing.countDown();
                        try {
                            block.await();
                        } catch (InterruptedException stopped) {
                            Thread.currentThread().interrupt();
                        }
                    });
                    completed.complete(null);
                } catch (IOException failure) {
                    completed.complete(failure);
                }
            }));
            assertTrue(writing.await(5, TimeUnit.SECONDS));
            work.dispose();
            assertInstanceOf(IOException.class, completed.get(5, TimeUnit.SECONDS));
            assertFalse(work.edit(() -> { throw new AssertionError("停用后不能排队"); }));
            assertEquals("原来的导出", Files.readString(destination));
            try (var files = Files.list(temporary)) {
                assertEquals(1, files.count());
            }
        } finally {
            work.dispose();
            block.countDown();
        }
    }

    @Test
    void writeErrorPreservesThePreviousOutputAndClearsTheTemporaryFile() throws IOException {
        Path destination = Files.writeString(temporary.resolve("archive.zip"), "existing");
        var work = new StagingWork();
        try {
            IOException disk = new IOException("模拟写入中断");
            IOException failure = assertThrows(IOException.class, () -> work.write(destination, partial -> {
                Files.writeString(partial, "partial");
                throw disk;
            }));
            assertSame(disk, failure);
            assertEquals("existing", Files.readString(destination));
            try (var files = Files.list(temporary)) {
                assertEquals(1, files.count());
            }
        } finally {
            work.dispose();
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aFailedCopyCanCleanUpItsReadOnlyTemporaryFile() throws IOException {
        Path destination = temporary.resolve("destination.txt");
        var work = new StagingWork();
        try {
            IOException failure = new IOException("复制失败");
            assertSame(failure, assertThrows(IOException.class, () -> work.write(destination, partial -> {
                Files.writeString(partial, "临时副本");
                Files.setAttribute(partial, "dos:readonly", true);
                throw failure;
            })));
            try (var paths = Files.list(temporary)) {
                assertEquals(0, paths.count());
            }
        } finally {
            work.dispose();
        }
    }
}
