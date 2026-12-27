package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;

import java.util.Map;

/** 把生命周期的转移规则留在当前状态中，加载和卸载步骤在内核线程上执行。 */
sealed interface FiberState {
    FiberState PENDING = new PendingState();
    FiberState LOADING = new LoadingState();
    FiberState ACTIVE = new ActiveState();
    FiberState FAILED = new FailedState();
    FiberState DISPOSED = new DisposedState();

    default void enter(Fiber fiber) {}
    default boolean startIfReady(Fiber fiber, Map<String, ServiceRegistry.Registration> services) { return false; }
    default boolean onServicesChanged(Fiber fiber, Map<String, ServiceRegistry.Registration> services) { return false; }
    default void onServiceLost(Fiber fiber) {}
    default void onStarted(Fiber fiber) {}
    default void onError(Fiber fiber) {}
    default void onEnable(Fiber fiber) {}
    default void onDisable(Fiber fiber) { fiber.transition(DISPOSED); }

    default EntryStatus status() {
        throw new IllegalStateException("生命周期的瞬态不能生成条目快照");
    }

    final class PendingState implements FiberState {
        @Override
        public boolean startIfReady(Fiber fiber, Map<String, ServiceRegistry.Registration> services) {
            if (!fiber.missingServices(services).isEmpty()) {
                return false;
            }
            fiber.transition(LOADING);
            fiber.apply(services);
            return true;
        }

        @Override
        public EntryStatus status() {
            return EntryStatus.PENDING;
        }
    }

    final class LoadingState implements FiberState {
        @Override
        public void onStarted(Fiber fiber) {
            fiber.transition(ACTIVE);
        }

        @Override
        public void onError(Fiber fiber) {
            fiber.transition(new UnloadingState(FAILED));
        }
    }

    final class ActiveState implements FiberState {
        @Override
        public boolean onServicesChanged(Fiber fiber, Map<String, ServiceRegistry.Registration> services) {
            if (fiber.hasBindings(services)) {
                return false;
            }
            if (fiber.missingServices(services).isEmpty() && fiber.hasDependencyCycle(services)) {
                fiber.failDependencyCycle();
            } else {
                onServiceLost(fiber);
            }
            return true;
        }

        @Override
        public void onServiceLost(Fiber fiber) {
            fiber.transition(new UnloadingState(PENDING));
        }

        @Override
        public void onError(Fiber fiber) {
            fiber.transition(new UnloadingState(FAILED));
        }

        @Override
        public void onDisable(Fiber fiber) {
            fiber.transition(new UnloadingState(DISPOSED));
        }

        @Override
        public EntryStatus status() {
            return EntryStatus.ACTIVE;
        }
    }

    record UnloadingState(FiberState next) implements FiberState {
        @Override
        public void enter(Fiber fiber) {
            fiber.release();
            fiber.transition(next);
        }
    }

    final class FailedState implements FiberState {
        @Override
        public EntryStatus status() {
            return EntryStatus.FAILED;
        }
    }

    final class DisposedState implements FiberState {
        @Override
        public void onEnable(Fiber fiber) {
            fiber.prepareStart();
        }

        @Override
        public EntryStatus status() {
            return EntryStatus.DISABLED;
        }
    }
}
