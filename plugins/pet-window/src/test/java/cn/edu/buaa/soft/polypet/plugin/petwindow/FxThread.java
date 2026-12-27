package cn.edu.buaa.soft.polypet.plugin.petwindow;

import javafx.application.Platform;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测试共用的 JavaFX 线程。一个进程里 JavaFX 只能启动一次，退出后不能再启动，
 * 所以各测试类都从这里取得它，不自行启动或退出，由测试进程结束时一并关闭。
 */
final class FxThread {

    private static boolean started;

    private FxThread() {
    }

    static synchronized void start() throws InterruptedException {
        if (started) {
            return;
        }
        var ready = new CountDownLatch(1);
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            ready.countDown();
        });
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        started = true;
    }

    /** 在 JavaFX 线程上执行，等它完成并转交其中的断言失败。 */
    static void run(Task action) throws Exception {
        start();
        var task = new FutureTask<Void>(() -> {
            action.run();
            return null;
        });
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    @FunctionalInterface
    interface Task {
        void run() throws Exception;
    }
}
