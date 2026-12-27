package cn.edu.buaa.soft.polypet.plugin.petwindow;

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

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 测试用的 Context：登记的东西都能撤销，{@code ui} 任务排队、由测试决定何时执行，日志记下来供断言。
 * 不模拟内核的线程和故障计数。
 */
final class FakeContext implements Context {

    final Map<ServiceKey<?>, Object> provided = new HashMap<>();
    final Map<String, Object> listeners = new HashMap<>();
    final List<Runnable> uiQueue = new ArrayList<>();
    final List<String> warnings = new ArrayList<>();
    final List<String> errors = new ArrayList<>();
    private final Map<ServiceKey<?>, Object> available = new HashMap<>();
    private final List<Disposable> registrations = new ArrayList<>();
    private Path dataDir;

    /** 让 {@code get}、{@code find} 能取到这项服务。 */
    <T> FakeContext with(ServiceKey<T> key, T service) {
        available.put(key, service);
        return this;
    }

    FakeContext dataDir(Path directory) {
        dataDir = directory;
        return this;
    }

    /** 依次执行排队的界面任务，包括执行过程中新排进来的。 */
    void runUi() {
        while (!uiQueue.isEmpty()) {
            uiQueue.removeFirst().run();
        }
    }

    /** 模拟条目卸载：按登记的逆序撤销。 */
    void close() {
        for (Disposable registration : registrations.reversed()) {
            registration.dispose();
        }
        registrations.clear();
    }

    @SuppressWarnings("unchecked")
    <T> T listener(String eventName) {
        return (T) listeners.get(eventName);
    }

    @Override
    public <T> T get(ServiceKey<T> key) {
        return find(key).orElseThrow(() -> new IllegalStateException("没有服务 " + key.name()));
    }

    @Override
    public <T> Optional<T> find(ServiceKey<T> key) {
        return Optional.ofNullable(key.type().cast(available.get(key)));
    }

    @Override
    public <T> Disposable provide(ServiceKey<T> key, T service) {
        provided.put(key, service);
        return register(() -> provided.remove(key));
    }

    @Override
    public Disposable effect(EffectBody body) {
        try {
            return register(body.run());
        } catch (Exception failure) {
            throw new IllegalStateException("effect 获取资源失败", failure);
        }
    }

    @Override
    public <D extends Disposable> D track(D disposable) {
        register(disposable);
        return disposable;
    }

    @Override
    public <C> Disposable plugin(Plugin<C> child, C config) {
        throw new UnsupportedOperationException();
    }

    @Override
    public <P> Disposable on(EventKey<P> key, Consumer<P> listener) {
        return listen(key.name(), listener);
    }

    @Override
    public <P> void emit(EventKey<P> key, P payload) {
        throw new UnsupportedOperationException();
    }

    @Override
    public <P> boolean emitIf(EventKey<P> key, P payload, BooleanSupplier condition) {
        throw new UnsupportedOperationException();
    }

    @Override
    public <P, R> Disposable on(BailKey<P, R> key, Function<P, R> listener) {
        return listen(key.name(), listener);
    }

    @Override
    public <P, R> R bail(BailKey<P, R> key, P payload) {
        return null;
    }

    @Override
    public <P, R> Disposable on(WaterfallKey<P, R> key, Interceptor<P, R> listener) {
        return listen(key.name(), listener);
    }

    @Override
    public <P, R> R waterfall(WaterfallKey<P, R> key, P payload, Supplier<R> last) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Logger logger() {
        return new Logger() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }

            @Override
            public void warn(String message, Throwable error) {
                warnings.add(message);
            }

            @Override
            public void error(String message, Throwable error) {
                errors.add(message);
            }
        };
    }

    @Override
    public Path dataDir() {
        if (dataDir == null) {
            throw new UnsupportedOperationException("测试没有提供数据目录");
        }
        return dataDir;
    }

    @Override
    public Disposable setTimeout(Duration delay, Runnable task) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Disposable setInterval(Duration period, Runnable task) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void ui(Runnable action) {
        uiQueue.add(action);
    }

    private Disposable listen(String name, Object listener) {
        listeners.put(name, listener);
        return register(() -> listeners.remove(name, listener));
    }

    /** 登记撤销函数，返回只执行一次的句柄，与内核的句柄一样幂等。 */
    private Disposable register(Disposable cleanup) {
        Disposable[] once = {cleanup};
        Disposable handle = () -> {
            Disposable pending = once[0];
            once[0] = null;
            if (pending != null) {
                pending.dispose();
            }
        };
        registrations.add(handle);
        return handle;
    }
}
