package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.BailKey;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.Interceptor;
import cn.edu.buaa.soft.polypet.api.WaterfallKey;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** 按注册顺序在发出者的线程上同步分发。监听器只在所属上下文有效时运行。 */
final class EventBus {
    private final Subscriptions<EventKey<?>, Consumer<Object>> broadcasts = new Subscriptions<>();
    private final Subscriptions<BailKey<?, ?>, Function<Object, Object>> claims = new Subscriptions<>();
    private final Subscriptions<WaterfallKey<?, ?>, Interceptor<Object, Object>> waterfalls = new Subscriptions<>();

    <P> Disposable on(PluginContext owner, EventKey<P> key, Consumer<P> listener) {
        Objects.requireNonNull(listener, "广播监听器");
        return broadcasts.add(key, owner, payload -> owner.callListener(() -> {
            listener.accept(key.payloadType().cast(payload));
            return null;
        }));
    }

    <P> void emit(EventKey<P> key, P payload) {
        emitIf(key, payload, () -> true);
    }

    <P> boolean emitIf(EventKey<P> key, P payload, BooleanSupplier condition) {
        key.payloadType().cast(payload);
        var listeners = broadcasts.snapshot(key);
        if (!condition.getAsBoolean()) {
            return false;
        }
        for (Subscription<Consumer<Object>> subscription : listeners) {
            if (subscription.isCallable()) {
                subscription.owner.invoke("监听 " + key.name(), () -> subscription.listener.accept(payload));
            }
        }
        return true;
    }

    <P, R> Disposable on(PluginContext owner, BailKey<P, R> key, Function<P, R> listener) {
        Objects.requireNonNull(listener, "认领监听器");
        return claims.add(key, owner, payload -> {
            P value = key.payloadType().cast(payload);
            return key.resultType().cast(owner.callListener(() -> listener.apply(value)));
        });
    }

    <P, R> R bail(BailKey<P, R> key, P payload) {
        key.payloadType().cast(payload);
        for (Subscription<Function<Object, Object>> subscription : claims.snapshot(key)) {
            if (!subscription.isCallable()) {
                continue;
            }
            try {
                R result = key.resultType().cast(subscription.listener.apply(payload));
                subscription.owner.callbackSucceeded();
                if (result != null) {
                    return result;
                }
            } catch (Throwable error) {
                subscription.owner.callbackFailed("监听 " + key.name(), error);
            }
        }
        return null;
    }

    <P, R> Disposable on(PluginContext owner, WaterfallKey<P, R> key, Interceptor<P, R> listener) {
        Objects.requireNonNull(listener, "waterfall 监听器");
        return waterfalls.add(key, owner, (payload, next) -> {
            P value = key.payloadType().cast(payload);
            Supplier<R> typedNext = () -> key.resultType().cast(next.get());
            return key.resultType().cast(owner.callListener(() -> listener.intercept(value, typedNext)));
        });
    }

    <P, R> R waterfall(EffectScope emitter, WaterfallKey<P, R> key, P payload, Supplier<R> last) {
        key.payloadType().cast(payload);
        Objects.requireNonNull(last, "waterfall 默认处理器");
        boolean emitterCleanup = emitter.isDisposing();
        Next terminal = new Next(() -> key.resultType().cast(emitter.withCleanupMarker(emitterCleanup, last)));
        Object result = proceed(waterfalls.snapshot(key), 0, payload, terminal, "监听 " + key.name());
        terminal.rethrowFailure();
        return key.resultType().cast(result);
    }

    private Object proceed(List<Subscription<Interceptor<Object, Object>>> subscriptions, int index,
                           Object payload, Next terminal, String operation) {
        while (index < subscriptions.size()) {
            Subscription<Interceptor<Object, Object>> subscription = subscriptions.get(index++);
            if (!subscription.isCallable()) {
                continue;
            }
            int nextIndex = index;
            Next next = new Next(() -> proceed(subscriptions, nextIndex, payload, terminal, operation));
            try {
                Object result = subscription.listener.intercept(payload, next);
                subscription.owner.callbackSucceeded();
                return result;
            } catch (Throwable error) {
                if (next.failure != error) {
                    subscription.owner.callbackFailed(operation, error);
                }
                return next.get();
            } finally {
                next.action = null;
            }
        }
        return terminal.get();
    }

    private static final class Next implements Supplier<Object> {
        private final Thread thread = Thread.currentThread();
        private Supplier<?> action;
        private boolean called;
        private Object result;
        private Throwable failure;

        private Next(Supplier<?> action) {
            this.action = action;
        }

        @Override
        public Object get() {
            if (Thread.currentThread() != thread || (!called && action == null)) {
                throw new IllegalStateException("next 必须在 waterfall 分发线程的本次调用中执行");
            }
            if (!called) {
                called = true;
                try {
                    result = action.get();
                } catch (RuntimeException | Error error) {
                    failure = error;
                } finally {
                    action = null;
                }
            }
            rethrowFailure();
            return result;
        }

        private void rethrowFailure() {
            if (failure instanceof RuntimeException error) {
                throw error;
            }
            if (failure instanceof Error error) {
                throw error;
            }
        }
    }

    private static final class Subscription<L> {
        private final PluginContext owner;
        private final L listener;
        private volatile boolean active = true;

        private Subscription(PluginContext owner, L listener) {
            this.owner = owner;
            this.listener = listener;
        }

        private boolean isCallable() {
            return active && owner.isReady();
        }
    }

    private static final class Subscriptions<K, L> {
        private final Map<K, List<Subscription<L>>> byKey = new HashMap<>();

        private synchronized Disposable add(K key, PluginContext owner, L listener) {
            Objects.requireNonNull(key, "事件键");
            Subscription<L> subscription = new Subscription<>(owner, listener);
            byKey.computeIfAbsent(key, ignored -> new ArrayList<>()).add(subscription);
            return () -> remove(key, subscription);
        }

        private synchronized List<Subscription<L>> snapshot(K key) {
            return List.copyOf(byKey.getOrDefault(key, List.of()));
        }

        private synchronized void remove(K key, Subscription<L> subscription) {
            if (subscription.active) {
                subscription.active = false;
                List<Subscription<L>> listeners = byKey.get(key);
                listeners.remove(subscription);
                if (listeners.isEmpty()) {
                    byKey.remove(key);
                }
            }
        }
    }
}
