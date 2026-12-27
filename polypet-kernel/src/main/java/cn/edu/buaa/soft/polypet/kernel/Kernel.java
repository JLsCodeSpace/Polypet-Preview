package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import javafx.application.Platform;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** 管理同一应用内的插件条目。生命周期操作排到内核线程，查询返回稳定的不可变快照。 */
public final class Kernel implements AutoCloseable {
    private final PluginSource source;
    private final Path dataRoot;
    private final Consumer<Runnable> ui;
    private final BiFunction<String, PluginSource.Definition, Logger> loggers;
    private final AtomicBoolean refreshQueued = new AtomicBoolean();
    private final ThreadLocal<Boolean> disposing = new ThreadLocal<>();
    private final ResourceOperations resourceOperations = new ResourceOperations();
    private final Map<String, Fiber> fibers = new LinkedHashMap<>();
    private final EventBus events = new EventBus();
    private final ServiceRegistry services = new ServiceRegistry(this::servicesChanged);
    private final ScheduledThreadPoolExecutor timers = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("polypet-timer").factory());
    private final LifecycleExecutor lifecycle = new LifecycleExecutor();
    private volatile Map<String, EntryInfo> snapshots = Map.of();

    /** 使用 JavaFX 队列和控制台日志。宿主需要先初始化 JavaFX，才能运行调用界面的插件。 */
    public Kernel(PluginSource source, Path homeDirectory) {
        this(source, homeDirectory, Platform::runLater, Kernel::systemLogger);
    }

    /**
     * 由宿主指定界面队列和每个条目的日志实现。ui 应当异步排队，日志工厂需线程安全。
     * 日志实现可以用清单中的版本和收到的条目 id 生成 error.log 记录。
     */
    public Kernel(PluginSource source, Path homeDirectory, Consumer<Runnable> ui,
                  BiFunction<String, PluginSource.Definition, Logger> loggers) {
        this.source = Objects.requireNonNull(source, "插件来源");
        this.dataRoot = Objects.requireNonNull(homeDirectory, "应用目录").toAbsolutePath().normalize().resolve("data");
        this.ui = Objects.requireNonNull(ui, "界面任务队列");
        this.loggers = Objects.requireNonNull(loggers, "日志工厂");
        this.timers.setRemoveOnCancelPolicy(true);
    }

    /**
     * 挂载一个配置条目，完成后得到首个稳定状态。缺包条目保留原位置，启用时报告故障。
     * 重复 id 或初始停用必需条目时失败。
     */
    public CompletableFuture<EntryInfo> mount(KernelEntry entry) {
        Objects.requireNonNull(entry, "待挂载条目");
        return lifecycle.submit(() -> {
            Path directory = dataRoot.resolve(entry.id());
            if (fibers.keySet().stream().map(dataRoot::resolve).anyMatch(directory::equals)) {
                throw new IllegalArgumentException("条目 id 或数据目录已存在：" + entry.id());
            }
            Fiber fiber = new Fiber(this, source, entry, directory);
            requireAllowed(fiber.essential(), entry.enabled(), entry.id());
            fibers.put(entry.id(), fiber);
            reconcileAndPublish();
            return snapshots.get(entry.id());
        });
    }

    /** 按挂载顺序返回只读条目快照，可从任何线程读取。 */
    public List<EntryInfo> entries() {
        return List.copyOf(snapshots.values());
    }

    /**
     * 立即校验条目 id 和必需条目限制，异步启停并发出状态变化。配置持久化由调用方负责。
     * 已是目标启停状态时保留原状态。启用停用中的条目时，先停用提供同一服务的其他条目，
     * 整个替换只发布一次快照。对方是必需条目时异步结果失败，双方都保持原状。
     */
    public CompletableFuture<EntryInfo> setEnabled(String id, boolean enabled) {
        EntryInfo entry = snapshots.get(Objects.requireNonNull(id, "条目 id"));
        if (entry == null) {
            throw new IllegalArgumentException("没有这个条目：" + id);
        }
        requireAllowed(entry.essential(), enabled, id);
        return lifecycle.submit(() -> {
            Fiber fiber = requireFiber(id);
            requireAllowed(fiber.essential(), enabled, id);
            if (enabled && fiber.isDisabled()) {
                stopCompetitors(fiber);
            }
            fiber.setEnabled(enabled);
            reconcileAndPublish();
            return snapshots.get(id);
        });
    }

    /** 先确认每个竞争条目都允许停用，再一起停用，避免只停了一部分就失败。 */
    private void stopCompetitors(Fiber starting) {
        List<Fiber> competitors = fibers.values().stream()
                .filter(other -> !other.isDisabled() && other.competesWith(starting)).toList();
        competitors.forEach(other -> requireAllowed(other.essential(), false, other.id()));
        competitors.forEach(other -> other.setEnabled(false));
    }

    /** 供加载器移除配置条目，撤销资源后从快照中删除。 */
    public CompletableFuture<Void> unmount(String id) {
        return lifecycle.submit(() -> {
            Fiber fiber = requireFiber(id);
            requireAllowed(fiber.essential(), false, id);
            fiber.setEnabled(false);
            fibers.remove(id);
            reconcileAndPublish();
            return null;
        });
    }

    /** 登记宿主服务（例如 loader 或 app），返回其撤销句柄。服务变动同样触发依赖解析。 */
    public <T> CompletableFuture<Disposable> provideHostService(ServiceKey<T> key, T service) {
        return lifecycle.submit(() -> {
            Disposable handle = services.provide(null, key, service);
            reconcileAndPublish();
            return handle;
        });
    }

    /** 排队停止全部插件和定时器。返回时可由宿主继续完成应用退出。 */
    public CompletableFuture<Void> shutdown() {
        return lifecycle.shutdown(this::stopAll);
    }

    /** 停止内核。在内核线程或资源获取、撤销函数中调用时只发起退出，避免等待当前操作。 */
    @Override
    public void close() {
        CompletableFuture<Void> completion = shutdown();
        if (!lifecycle.isCurrentThread() && !resourceOperations.containsCurrentThread()) {
            completion.join();
        }
    }

    ServiceRegistry services() {
        return services;
    }

    EventBus events() {
        return events;
    }

    ScheduledThreadPoolExecutor timers() {
        return timers;
    }

    EffectScope newEffectScope(EffectScope parent, Consumer<Throwable> reportError) {
        return new EffectScope(disposing, resourceOperations, parent, reportError);
    }

    void dispatchUi(Runnable task) {
        ui.accept(task);
    }

    Logger logger(String id, PluginSource.Definition definition) {
        return Objects.requireNonNull(loggers.apply(id, definition), "条目日志器");
    }

    void recordError(String id, PluginSource.Definition definition, PluginContext context,
                     String operation, Throwable error) {
        Logger logger = context == null ? systemLogger(id, definition) : context.logger();
        logger.error(operation, error);
    }

    void startChild(Runnable start) {
        if (lifecycle.isCurrentThread()) {
            start.run();
        } else {
            enqueueLifecycleChange(start);
        }
    }

    void enqueueLifecycleChange(Runnable change) {
        lifecycle.enqueue(() -> {
            change.run();
            reconcileAndPublish();
        });
    }

    void stopDependents(String provider) {
        for (Fiber dependent : fibers.values()) {
            if (dependent.isBoundTo(provider)) {
                dependent.dependencyLost();
            }
        }
    }

    /** 发现有提供方的依赖环，避免可选依赖互相触发无限重启。 */
    boolean hasDependencyCycle(Fiber root, Map<String, ServiceRegistry.Registration> available) {
        Set<Fiber> visited = new HashSet<>();
        Deque<Fiber> providers = new ArrayDeque<>();
        providers.push(root);
        while (!providers.isEmpty()) {
            for (String name : providers.pop().dependencies()) {
                ServiceRegistry.Registration binding = available.get(name);
                if (binding == null || binding.owner() == null) {
                    continue;
                }
                Fiber provider = fibers.get(binding.owner());
                if (provider == root) {
                    return true;
                }
                if (provider != null && visited.add(provider)) {
                    providers.push(provider);
                }
            }
        }
        return false;
    }

    private void servicesChanged() {
        if (refreshQueued.compareAndSet(false, true) && !lifecycle.enqueue(() -> {
            refreshQueued.set(false);
            reconcileAndPublish();
        })) {
            refreshQueued.set(false);
        }
    }

    private void reconcileAndPublish() {
        Map<String, ServiceRegistry.Registration> available;
        while (true) {
            available = services.snapshot();
            // 每次停用或启动都可能改变服务表。先撤销过期的绑定，再启动等待条目。
            Map<String, ServiceRegistry.Registration> current = available;
            if (!fibers.values().stream().anyMatch(fiber -> fiber.refresh(current))
                    && !fibers.values().stream().anyMatch(fiber -> fiber.startIfReady(current))) {
                break;
            }
        }

        Map<String, EntryInfo> before = snapshots;
        Map<String, EntryInfo> after = new LinkedHashMap<>();
        for (Fiber fiber : fibers.values()) {
            after.put(fiber.id(), fiber.snapshot(available));
        }
        snapshots = Collections.unmodifiableMap(after);
        for (EntryInfo entry : after.values()) {
            if (!entry.equals(before.get(entry.id()))) {
                events.emit(LoaderService.CHANGED, entry);
            }
        }
    }

    private Fiber requireFiber(String id) {
        Fiber fiber = fibers.get(id);
        if (fiber == null) {
            throw new IllegalArgumentException("没有这个条目：" + id);
        }
        return fiber;
    }

    private static void requireAllowed(boolean essential, boolean enabled, String id) {
        if (essential && !enabled) {
            throw new IllegalStateException("不能停用必需条目：" + id);
        }
    }

    private void stopAll() {
        try {
            List.copyOf(fibers.values()).reversed().forEach(fiber -> fiber.setEnabled(false));
            fibers.clear();
            services.clear();
            snapshots = Map.of();
        } finally {
            resourceOperations.awaitCompletion();
            timers.shutdownNow();
        }
    }

    private static Logger systemLogger(String id, PluginSource.Definition definition) {
        System.Logger logger = System.getLogger("Polypet " + id + " [" + definition.packageInfo().version() + "]");
        return new Logger() {
            @Override public void info(String message) { logger.log(System.Logger.Level.INFO, message); }
            @Override public void warn(String message) { logger.log(System.Logger.Level.WARNING, message); }
            @Override public void warn(String message, Throwable error) { logger.log(System.Logger.Level.WARNING, message, error); }
            @Override public void error(String message, Throwable error) { logger.log(System.Logger.Level.ERROR, message, error); }
        };
    }
}
