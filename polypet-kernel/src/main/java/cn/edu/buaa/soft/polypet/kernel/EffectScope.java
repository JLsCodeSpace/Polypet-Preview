package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.EffectBody;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** 管理一次插件启动期间的注册，任何线程都可登记或提前撤销。 */
final class EffectScope {
    static final Disposable NO_OP = () -> {};

    private final Set<Handle> effects = new LinkedHashSet<>();
    private final Set<Handle> children = new LinkedHashSet<>();
    private final ThreadLocal<Boolean> disposing;
    private final ResourceOperations resourceOperations;
    private final EffectScope parent;
    private final Consumer<Throwable> reportError;
    private ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private volatile boolean ready;
    private volatile boolean open = true;

    EffectScope(ThreadLocal<Boolean> disposing, ResourceOperations resourceOperations, EffectScope parent,
                Consumer<Throwable> reportError) {
        this.disposing = disposing;
        this.resourceOperations = resourceOperations;
        this.parent = parent;
        this.reportError = reportError;
    }

    boolean isOpen() {
        return open && (parent == null || parent.isOpen());
    }

    boolean isReady() {
        return ready && isOpen();
    }

    /** 初始化成功后按提交顺序安排 UI 和定时器。子插件与父插件共同就绪。 */
    void activate() {
        if (parent == null) {
            drainPending();
        } else {
            parent.whenReady(this::drainPending);
        }
    }

    void whenReady(Runnable submit) {
        synchronized (this) {
            if (!isOpen()) {
                return;
            }
            if (pending != null) {
                pending.addLast(submit);
                return;
            }
        }
        submit.run();
    }

    private void drainPending() {
        while (true) {
            Runnable submit;
            synchronized (this) {
                if (!isOpen() || pending == null) {
                    return;
                }
                ready = true;
                submit = pending.pollFirst();
                if (submit == null) {
                    pending = null;
                    return;
                }
            }
            submit.run();
        }
    }

    boolean isDisposing() {
        return Boolean.TRUE.equals(disposing.get());
    }

    /** 在指定的撤销标记下执行同步回调，退出时恢复调用处的标记。 */
    <T> T withCleanupMarker(boolean cleanup, Supplier<T> callback) {
        boolean previous = isDisposing();
        if (cleanup == previous) {
            return callback.get();
        }
        setCleanupMarker(cleanup);
        try {
            return callback.get();
        } finally {
            setCleanupMarker(previous);
        }
    }

    private void setCleanupMarker(boolean cleanup) {
        if (cleanup) {
            disposing.set(true);
        } else {
            disposing.remove();
        }
    }

    /** 在锁内原子完成内核登记和托管。acquire 只做内核登记，不调用插件代码。 */
    synchronized Disposable register(Supplier<Disposable> acquire) {
        if (!isOpen()) {
            return NO_OP;
        }
        Handle handle = new Handle(effects);
        handle.action = Objects.requireNonNull(acquire.get());
        effects.add(handle);
        return handle;
    }

    /** 启动成功后才开始计时，提前撤销的定时器不会进入执行器。 */
    synchronized Disposable registerTimer(Function<Disposable, Disposable> start) {
        if (!isOpen()) {
            return NO_OP;
        }
        Handle handle = new Handle(effects);
        handle.action = NO_OP;
        effects.add(handle);
        whenReady(() -> {
            synchronized (EffectScope.this) {
                if (handle.action != null && isOpen()) {
                    handle.action = start.apply(handle);
                }
            }
        });
        return handle;
    }

    Disposable adopt(Disposable cleanup) {
        return adopt(cleanup, effects);
    }

    Disposable acquire(EffectBody body) {
        Objects.requireNonNull(body, "effect 主体");
        resourceOperations.enter();
        try {
            Disposable cleanup;
            try {
                cleanup = body.run();
            } catch (Throwable error) {
                throw new IllegalStateException("effect 获取资源失败", error);
            }
            if (cleanup == null) {
                throw new IllegalStateException("effect 必须返回撤销函数");
            }
            return adopt(cleanup);
        } finally {
            resourceOperations.leave();
        }
    }

    Disposable adoptChild(Disposable cleanup) {
        return adopt(cleanup, children);
    }

    private Disposable adopt(Disposable action, Set<Handle> registrations) {
        Objects.requireNonNull(action, "撤销函数");
        synchronized (this) {
            if (isOpen()) {
                Handle handle = new Handle(registrations);
                handle.action = action;
                registrations.add(handle);
                return handle;
            }
            resourceOperations.enter();
        }
        completeCleanup(action);
        return NO_OP;
    }

    synchronized void stopAccepting() {
        open = false;
        pending = null;
    }

    /** 先卸载子插件，再逆序撤销普通注册。执行插件的撤销函数时不持锁。 */
    void close() {
        List<Handle> childOrder;
        List<Handle> effectOrder;
        synchronized (this) {
            stopAccepting();
            childOrder = List.copyOf(children);
            effectOrder = List.copyOf(effects);
        }
        childOrder.reversed().forEach(Disposable::dispose);
        effectOrder.reversed().forEach(Disposable::dispose);
    }

    /** 调用方在移交资源时已登记操作，清理结束后才解除退出等待。 */
    private void completeCleanup(Disposable action) {
        try {
            withCleanupMarker(true, () -> {
                try {
                    action.dispose();
                } catch (Throwable error) {
                    reportError.accept(error);
                }
                return null;
            });
        } finally {
            resourceOperations.leave();
        }
    }

    private final class Handle implements Disposable {
        private final Set<Handle> registrations;
        private Disposable action;

        private Handle(Set<Handle> registrations) {
            this.registrations = registrations;
        }

        @Override
        public void dispose() {
            Disposable cleanup;
            synchronized (EffectScope.this) {
                cleanup = action;
                if (cleanup == null) {
                    return;
                }
                // 撤销开始和移出托管集合之间，关闭线程不能观察到空档。
                resourceOperations.enter();
                action = null;
                registrations.remove(this);
            }
            completeCleanup(cleanup);
        }
    }
}
