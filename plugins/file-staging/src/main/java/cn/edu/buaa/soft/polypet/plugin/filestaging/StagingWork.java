package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Disposable;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** 串行处理清单变更。大文件读写有独立队列，停用时关闭两者并禁止旧实例提交。 */
final class StagingWork implements Disposable {
    private final ExecutorService entries = singleWorker("polypet-staging-entries");
    private final ExecutorService exports = singleWorker("polypet-staging-exports");
    private volatile boolean active = true;

    private static ExecutorService singleWorker(String name) {
        return Executors.newSingleThreadExecutor(Thread.ofVirtual().name(name).factory());
    }

    boolean active() {
        return active;
    }

    boolean edit(Runnable task) {
        return submit(entries, task);
    }

    boolean export(Runnable task) {
        return submit(exports, task);
    }

    private boolean submit(ExecutorService executor, Runnable task) {
        if (!active) {
            return false;
        }
        try {
            executor.execute(task);
            return true;
        } catch (RejectedExecutionException closed) {
            return false;
        }
    }

    void checkActive() throws InterruptedIOException {
        if (!active || Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("暂存区已停用，操作已取消");
        }
    }

    /** 在目标旁写临时文件，成功后原子替换。关闭时只与最后一次移动互斥。 */
    void write(Path destination, FileWriter writer) throws IOException {
        publish(destination, true, false, writer);
    }

    /** 移动导出需要核对发布的文件，在临时文件仍由本次任务独占时取得凭据。 */
    Optional<PublishedFile> publish(Path destination, boolean replace, boolean verify, FileWriter writer)
            throws IOException {
        checkActive();
        Path parent = destination.toAbsolutePath().getParent();
        if (parent == null) {
            throw new IOException("目标位置缺少文件名");
        }
        try (var temporary = new TemporaryFile(Files.createTempFile(parent, ".polypet-", ".tmp"))) {
            writer.write(temporary.path());
            PublishedFile captured = verify ? PublishedFile.capture(temporary.path(), destination, this) : null;
            commit(temporary.path(), destination, replace);
            return captured == null ? Optional.empty() : Optional.of(captured.afterPublish());
        }
    }

    private synchronized void commit(Path temporary, Path destination, boolean replace) throws IOException {
        checkActive();
        if (replace) {
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } else {
            Files.move(temporary, destination);
        }
    }

    synchronized void moveAtomic(Path previous, Path destination) throws IOException {
        checkActive();
        Files.move(previous, destination, StandardCopyOption.ATOMIC_MOVE);
    }

    synchronized void commit(FileCheck action) throws IOException {
        checkActive();
        action.check();
    }

    @Override
    public void dispose() {
        synchronized (this) {
            active = false;
        }
        entries.shutdownNow();
        exports.shutdownNow();
    }

    @FunctionalInterface
    interface FileWriter {
        void write(Path path) throws IOException;
    }

    @FunctionalInterface
    interface FileCheck {
        void check() throws IOException;
    }

    private record TemporaryFile(Path path) implements AutoCloseable {
        @Override
        public void close() throws IOException {
            StagingFiles.discardCopy(path);
        }
    }
}
