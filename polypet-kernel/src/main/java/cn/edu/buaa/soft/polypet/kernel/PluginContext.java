package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.BailKey;
import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.EffectBody;
import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.Interceptor;
import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.WaterfallKey;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** 一次插件启动所拥有的上下文，停用后不会被下一次启动复用。 */
final class PluginContext implements Context {
    private final Kernel kernel;
    private final PluginSource.Definition definition;
    private final String entryId;
    private final String serviceOwner;
    private final Path directory;
    private final Map<String, ServiceRegistry.Registration> bindings;
    private final Logger logger;
    private final BiConsumer<PluginContext, String> fail;
    private final FaultWindow faults = new FaultWindow(System::nanoTime);
    private final EffectScope effects;
    private final AtomicLong childIds = new AtomicLong();

    PluginContext(Kernel kernel, EffectScope parent, PluginSource.Definition definition, String entryId, String serviceOwner,
                  Path directory, Map<String, ServiceRegistry.Registration> bindings,
                  BiConsumer<PluginContext, String> fail) {
        this.kernel = kernel;
        this.definition = definition;
        this.entryId = entryId;
        this.serviceOwner = serviceOwner;
        this.directory = directory;
        this.bindings = bindings;
        this.fail = fail;
        this.logger = kernel.logger(entryId, definition);
        this.effects = kernel.newEffectScope(parent, error -> callbackFailed("撤销注册", error));
    }

    @Override
    public <T> T get(ServiceKey<T> key) {
        requireDeclared(key, false);
        return ServiceRegistry.lookup(bindings, key).orElseThrow(() ->
                new IllegalStateException("服务 " + key.name() + " 的绑定与声明类型不一致"));
    }

    @Override
    public <T> Optional<T> find(ServiceKey<T> key) {
        requireDeclared(key, true);
        return ServiceRegistry.lookup(bindings, key);
    }

    private void requireDeclared(ServiceKey<?> key, boolean allowOptional) {
        String name = key.name();
        if (!definition.inject().contains(name) && !(allowOptional && definition.optional().contains(name))) {
            throw new IllegalStateException("条目 " + entryId + " 未声明所请求的服务 " + name);
        }
    }

    @Override
    public <T> Disposable provide(ServiceKey<T> key, T service) {
        return effects.register(() -> kernel.services().provide(serviceOwner, key, service));
    }

    @Override
    public Disposable effect(EffectBody body) {
        return effects.acquire(body);
    }

    @Override
    public <D extends Disposable> D track(D disposable) {
        effects.adopt(disposable);
        return disposable;
    }

    @Override
    public <C> Disposable plugin(Plugin<C> plugin, C config) {
        Objects.requireNonNull(plugin, "子插件");
        if (!isOpen()) {
            return EffectScope.NO_OP;
        }
        String childId = Long.toString(childIds.incrementAndGet());
        AtomicReference<Disposable> ownership = new AtomicReference<>();
        PluginContext child = new PluginContext(kernel, effects, definition, entryId + "/" + childId, serviceOwner,
                directory.resolve(".children").resolve(childId), bindings,
                (context, reason) -> ownership.get().dispose());
        Disposable handle = effects.adoptChild(child::close);
        ownership.set(handle);
        kernel.startChild(() -> {
            if (!isOpen() || !child.isOpen()) {
                return;
            }
            try {
                plugin.apply(child, config);
                child.activate();
            } catch (Throwable error) {
                child.logger.error("子插件启动失败", error);
                handle.dispose();
            }
        });
        return handle;
    }

    @Override
    public <P> Disposable on(EventKey<P> key, Consumer<P> listener) {
        return effects.register(() -> kernel.events().on(this, key, listener));
    }

    @Override
    public <P> void emit(EventKey<P> key, P payload) {
        if (canSend()) {
            kernel.events().emit(key, payload);
        }
    }

    @Override
    public <P> boolean emitIf(EventKey<P> key, P payload, BooleanSupplier condition) {
        return kernel.events().emitIf(key, payload, condition);
    }

    @Override
    public <P, R> Disposable on(BailKey<P, R> key, Function<P, R> listener) {
        return effects.register(() -> kernel.events().on(this, key, listener));
    }

    @Override
    public <P, R> R bail(BailKey<P, R> key, P payload) {
        return canSend() ? kernel.events().bail(key, payload) : null;
    }

    @Override
    public <P, R> Disposable on(WaterfallKey<P, R> key, Interceptor<P, R> listener) {
        return effects.register(() -> kernel.events().on(this, key, listener));
    }

    @Override
    public <P, R> R waterfall(WaterfallKey<P, R> key, P payload, Supplier<R> last) {
        return canSend() ? kernel.events().waterfall(effects, key, payload, last) : null;
    }

    private boolean canSend() {
        return isOpen() || effects.isDisposing();
    }

    @Override
    public String entryId() {
        return serviceOwner;
    }

    @Override
    public Logger logger() {
        return logger;
    }

    @Override
    public Path dataDir() {
        try {
            return Files.createDirectories(directory);
        } catch (IOException error) {
            throw new UncheckedIOException("无法创建条目的数据目录：" + entryId, error);
        }
    }

    @Override
    public Disposable setTimeout(Duration delay, Runnable task) {
        Objects.requireNonNull(task, "定时任务");
        long nanos = delayNanos(delay, false);
        return effects.registerTimer(handle -> {
            ScheduledFuture<?> timer = kernel.timers().schedule(() -> {
                try {
                    invoke("执行定时任务", task);
                } finally {
                    handle.dispose();
                }
            }, nanos, TimeUnit.NANOSECONDS);
            return () -> timer.cancel(false);
        });
    }

    @Override
    public Disposable setInterval(Duration period, Runnable task) {
        Objects.requireNonNull(task, "定时任务");
        long nanos = delayNanos(period, true);
        return effects.registerTimer(handle -> {
            ScheduledFuture<?> timer = kernel.timers().scheduleAtFixedRate(
                    () -> invoke("执行周期任务", task), nanos, nanos, TimeUnit.NANOSECONDS);
            return () -> timer.cancel(false);
        });
    }

    private static long delayNanos(Duration duration, boolean repeat) {
        if (duration.isNegative() || (repeat && duration.isZero())) {
            throw new IllegalArgumentException(repeat ? "定时周期必须为正" : "定时延迟不能为负");
        }
        try {
            return duration.toNanos();
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    @Override
    public void ui(Runnable action) {
        Objects.requireNonNull(action, "界面任务");
        if (effects.isDisposing()) {
            submitUi(action, true);
        } else {
            effects.whenReady(() -> submitUi(action, false));
        }
    }

    private void submitUi(Runnable action, boolean cleanup) {
        try {
            kernel.dispatchUi(() -> {
                if (cleanup || isReady()) {
                    runCallback("执行界面任务", action);
                }
            });
        } catch (Throwable error) {
            callbackFailed("提交界面任务", error);
        }
    }

    boolean isOpen() {
        return effects.isOpen();
    }

    boolean isReady() {
        return effects.isReady();
    }

    void activate() {
        effects.activate();
    }

    <T> T callListener(Supplier<T> listener) {
        return effects.withCleanupMarker(false, listener);
    }

    void stopAccepting() {
        effects.stopAccepting();
    }

    void close() {
        effects.close();
    }

    void invoke(String operation, Runnable action) {
        if (isReady()) {
            runCallback(operation, action);
        }
    }

    private void runCallback(String operation, Runnable action) {
        try {
            action.run();
            callbackSucceeded();
        } catch (Throwable error) {
            callbackFailed(operation, error);
        }
    }

    void callbackSucceeded() {
        faults.recordSuccess();
    }

    void callbackFailed(String operation, Throwable error) {
        boolean trip = isOpen() && faults.recordFailure();
        logger.error(operation + "失败", error);
        if (trip) {
            kernel.enqueueLifecycleChange(() -> {
                if (isOpen()) {
                    fail.accept(this, "插件在 10 秒内连续三次回调失败（" + operation + "）");
                }
            });
        }
    }
}
