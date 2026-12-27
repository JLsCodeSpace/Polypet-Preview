package cn.edu.buaa.soft.polypet.kernel.startup;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SingleInstanceTest {

    @TempDir
    Path directory;

    @Test
    void locksOneHomeUntilClosedAndAllowsOtherHomes() throws IOException {
        AppPaths firstHome = new AppPaths(directory.resolve("first"));
        AppPaths otherHome = new AppPaths(directory.resolve("second"));

        try (var first = SingleInstance.tryAcquire(firstHome).orElseThrow();
             var other = SingleInstance.tryAcquire(otherHome).orElseThrow()) {
            for (int attempt = 0; attempt < 3; attempt++) {
                assertTrue(SingleInstance.tryAcquire(firstHome).isEmpty());
            }
        }

        try (var reopened = SingleInstance.tryAcquire(firstHome).orElseThrow()) {
            assertTrue(Files.isRegularFile(firstHome.lockFile()));
            assertTrue(SingleInstance.tryAcquire(firstHome).isEmpty());
        }
    }

    @Test
    void cannotAcquireLockWhenDataPathIsAFile() throws IOException {
        Path file = Files.createFile(directory.resolve("file"));

        assertThrows(IOException.class, () -> SingleInstance.tryAcquire(new AppPaths(file)));
    }

    @Test
    void preventsASecondProcessFromLockingTheSameHome() throws Exception {
        AppPaths paths = new AppPaths(directory);

        try (var lock = SingleInstance.tryAcquire(paths).orElseThrow()) {
            assertEquals(LockProbe.ALREADY_RUNNING, runLockProbe(paths));
        }

        assertEquals(0, runLockProbe(paths));
    }

    private static int runLockProbe(AppPaths paths) throws IOException, InterruptedException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Process probe = new ProcessBuilder(java.toString(), "-cp", System.getProperty("java.class.path"),
                LockProbe.class.getName(), paths.homeDir().toString()).inheritIO().start();
        try {
            assertTrue(probe.waitFor(10, TimeUnit.SECONDS), "等待第二个 JVM 退出超时");
            return probe.exitValue();
        } finally {
            if (probe.isAlive()) {
                probe.destroyForcibly();
            }
        }
    }

    public static class LockProbe {

        static final int ALREADY_RUNNING = 2;

        /** 在另一个 JVM 尝试加锁，用退出码区分成功与锁已占用。 */
        public static void main(String[] args) throws IOException {
            var lock = SingleInstance.tryAcquire(new AppPaths(Path.of(args[0])));
            if (lock.isEmpty()) {
                System.exit(ALREADY_RUNNING);
            } else {
                lock.orElseThrow().close();
            }
        }
    }
}
