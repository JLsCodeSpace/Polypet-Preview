package cn.edu.buaa.soft.polypet.kernel;

import java.util.concurrent.Phaser;

/** 跟踪可能跨越卸载的资源获取与撤销。内核退出时等这些操作完成。 */
final class ResourceOperations {
    private final Phaser running = new Phaser(1);
    private final ThreadLocal<Integer> depth = new ThreadLocal<>();

    void enter() {
        running.register();
        Integer current = depth.get();
        depth.set(current == null ? 1 : current + 1);
    }

    void leave() {
        int current = depth.get();
        if (current == 1) {
            depth.remove();
        } else {
            depth.set(current - 1);
        }
        running.arriveAndDeregister();
    }

    boolean containsCurrentThread() {
        return depth.get() != null;
    }

    void awaitCompletion() {
        running.arriveAndAwaitAdvance();
    }
}
