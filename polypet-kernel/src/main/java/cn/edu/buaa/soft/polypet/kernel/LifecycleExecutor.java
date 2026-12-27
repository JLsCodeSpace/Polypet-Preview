package cn.edu.buaa.soft.polypet.kernel;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** 串行接收生命周期操作，退出时先执行已接收的操作，再关闭执行器。 */
final class LifecycleExecutor {
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = Thread.ofPlatform().daemon().name("polypet-kernel").unstarted(task);
        currentThread = thread;
        return thread;
    });
    private volatile Thread currentThread;
    private CompletableFuture<Void> shutdown;

    boolean isCurrentThread() {
        return Thread.currentThread() == currentThread;
    }

    synchronized boolean enqueue(Runnable task) {
        if (shutdown != null) {
            return false;
        }
        worker.execute(task);
        return true;
    }

    <T> CompletableFuture<T> submit(Supplier<T> action) {
        CompletableFuture<T> result = new CompletableFuture<>();
        if (!enqueue(() -> {
            try {
                result.complete(action.get());
            } catch (Throwable error) {
                result.completeExceptionally(error);
            }
        })) {
            result.completeExceptionally(new IllegalStateException("内核已关闭"));
        }
        return result;
    }

    synchronized CompletableFuture<Void> shutdown(Runnable cleanup) {
        if (shutdown == null) {
            CompletableFuture<Void> completion = new CompletableFuture<>();
            shutdown = completion;
            worker.execute(() -> {
                try {
                    cleanup.run();
                } catch (Throwable error) {
                    completion.completeExceptionally(error);
                } finally {
                    worker.shutdown();
                }
                completion.complete(null);
            });
        }
        return shutdown.copy();
    }
}
