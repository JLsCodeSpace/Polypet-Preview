package cn.edu.buaa.soft.polypet.kernel.startup;

import cn.edu.buaa.soft.polypet.api.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class KernelLogTest {

    @TempDir
    Path directory;

    @Test
    void recordsPluginIdentityAndFullErrorStack() throws IOException {
        AppPaths paths = new AppPaths(directory);
        Logger logger = new KernelLog(paths).forPlugin("xiaoxin-window", "0.1.0");

        logger.error("打开窗口失败", new IllegalStateException("测试异常"));

        String log = Files.readString(paths.errorLog());
        assertTrue(log.contains("条目 xiaoxin-window，版本 0.1.0"));
        assertTrue(log.contains("打开窗口失败"));
        assertTrue(log.contains("IllegalStateException: 测试异常"));
        assertTrue(log.contains("KernelLogTest.recordsPluginIdentityAndFullErrorStack"));
    }

    @Test
    void rotatesPreviousLogAndWritesTheNewError() throws IOException {
        AppPaths paths = new AppPaths(directory);
        Files.createDirectories(paths.errorLog().getParent());
        String oldContents = "a".repeat(1024 * 1024);
        Files.writeString(paths.errorLog(), oldContents);

        new KernelLog(paths).forKernel().error("新的错误", null);

        assertEquals(oldContents, Files.readString(paths.errorLog().resolveSibling("error.log.1")));
        assertTrue(Files.readString(paths.errorLog()).contains("新的错误"));
    }

    @Test
    void acceptsConcurrentErrorsFromDifferentEntries() throws Exception {
        AppPaths paths = new AppPaths(directory);
        KernelLog logs = new KernelLog(paths);
        try (var threads = Executors.newFixedThreadPool(4)) {
            var writes = threads.invokeAll(IntStream.range(0, 12)
                    .<Callable<Void>>mapToObj(index -> () -> {
                        logs.forPlugin("sample-" + index, "1").error("测试错误 #" + index, null);
                        return null;
                    })
                    .toList());
            for (var write : writes) {
                write.get();
            }
        }

        assertEquals(12, Files.readAllLines(paths.errorLog()).size());
    }

    @Test
    void loggingFailureDoesNotThrowToTheCaller() throws IOException {
        AppPaths paths = new AppPaths(directory);
        Files.createFile(paths.errorLog().getParent());

        assertDoesNotThrow(() -> new KernelLog(paths).forKernel().error("日志目录不可用", null));
    }
}
