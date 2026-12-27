package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

final class KernelTestSupport implements AutoCloseable {
    final Queue<Runnable> uiQueue = new ConcurrentLinkedQueue<>();
    final List<LoggedError> errors = new CopyOnWriteArrayList<>();
    final Kernel kernel;

    KernelTestSupport(Path home, PluginSource.Definition... definitions) {
        this(home, new ClasspathPluginSource(ActionPlugin.class.getClassLoader(), Arrays.stream(definitions)
                .map(definition -> new ClasspathPluginSource.EntryPoint(definition, ActionPlugin.class.getName()))
                .toList()));
    }

    KernelTestSupport(Path home, PluginSource source) {
        kernel = new Kernel(source, home, uiQueue::add, this::logger);
    }

    static PluginSource.Definition plugin(String id, List<String> inject, List<String> optional) {
        var info = new PackageInfo(id, id, "1.0.0", PackageCategory.FEATURE);
        return new PluginSource.Definition(id, info, "", false, inject, optional);
    }

    static PluginSource.Definition plugin(String id) {
        return plugin(id, List.of(), List.of());
    }

    static PluginSource.Definition provider(String id, boolean essential, String... provides) {
        var info = new PackageInfo(id, id, "1.0.0", PackageCategory.FEATURE);
        return new PluginSource.Definition(id, info, "", essential, List.of(), List.of(), List.of(provides));
    }

    EntryInfo mount(String id, Plugin<Void> apply) {
        return mount(id, true, apply);
    }

    EntryInfo mount(String id, boolean enabled, Plugin<Void> apply) {
        return finish(kernel.mount(new KernelEntry(id, id, new ActionConfig(apply), enabled)));
    }

    EntryInfo entry(String id) {
        return kernel.entries().stream().filter(entry -> entry.id().equals(id)).findFirst().orElseThrow();
    }

    void drainUi() {
        Runnable task;
        while ((task = uiQueue.poll()) != null) {
            task.run();
        }
    }

    static <T> T finish(CompletableFuture<T> result) {
        return result.orTimeout(5, TimeUnit.SECONDS).join();
    }

    private Logger logger(String id, PluginSource.Definition definition) {
        return new Logger() {
            @Override public void info(String message) {}
            @Override public void warn(String message) {}
            @Override public void warn(String message, Throwable error) {}
            @Override public void error(String message, Throwable error) {
                errors.add(new LoggedError(id, definition.packageInfo().version(), message, error));
            }
        };
    }

    @Override
    public void close() {
        finish(kernel.shutdown());
    }

    record LoggedError(String id, String version, String message, Throwable cause) {}

    record ActionConfig(Plugin<Void> action) {}

    public static final class ActionPlugin implements Plugin<ActionConfig> {
        @Override
        public void apply(Context ctx, ActionConfig config) throws Exception {
            config.action().apply(ctx, null);
        }
    }
}
