package cn.edu.buaa.soft.polypet.kernel.startup;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.service.app.AppService;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import cn.edu.buaa.soft.polypet.kernel.Kernel;
import cn.edu.buaa.soft.polypet.kernel.KernelEntry;
import cn.edu.buaa.soft.polypet.kernel.config.AppConfig;
import cn.edu.buaa.soft.polypet.kernel.config.ConfigStore;
import cn.edu.buaa.soft.polypet.kernel.jar.JarPluginSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 组合配置、插件来源、内核与宿主服务，负责一次完整的应用生命周期。
 *
 * <p>组合与资源所有权：宿主安排组件接入与释放顺序，各组件各自实现读写、加载或生命周期。
 */
final class KernelHost implements AppService {

    private final AppPaths paths;
    private final SingleInstance instance;
    private final Logger log;
    private final JarPluginSource source;
    private final Kernel kernel;
    private final HostLoaderService loader;
    private final Consumer<Runnable> ui;
    private final Consumer<Optional<String>> onClosed;
    private final CompletableFuture<Void> mounted = new CompletableFuture<>();
    private final AtomicBoolean exiting = new AtomicBoolean();

    private KernelHost(AppPaths paths, SingleInstance instance, ConfigStore store, AppConfig config,
                       JarPluginSource source, KernelLog logs, Consumer<Runnable> ui, Consumer<Optional<String>> onClosed) {
        this.paths = paths;
        this.instance = instance;
        this.source = source;
        this.ui = ui;
        this.onClosed = onClosed;
        log = logs.forKernel();
        kernel = new Kernel(source, paths.homeDir(), ui,
                (entryId, definition) -> logs.forPlugin(entryId, definition.packageInfo().version()));
        loader = new HostLoaderService(kernel, store, config, source.packages(), log);
    }

    /** 取得单实例锁后启动。关闭回调在释放锁后收到启动诊断，主动退出时收到空值。 */
    static Optional<KernelHost> start(AppPaths paths, ConfigStore store, KernelLog logs, Consumer<Runnable> ui,
                                      Consumer<String> notifyUser, Consumer<Optional<String>> onClosed) throws IOException {
        var acquired = SingleInstance.tryAcquire(paths);
        if (acquired.isEmpty()) {
            return Optional.empty();
        }
        SingleInstance instance = acquired.orElseThrow();
        JarPluginSource source = null;
        KernelHost host = null;
        try {
            ConfigStore.LoadResult loaded = store.load();
            loaded.brokenBackup().ifPresent(backup -> notifyUser.accept("已恢复默认配置，原文件备份在：" + backup));
            AppConfig config = loaded.config();
            JarPluginSource.cleanPreviousSessions(paths, logs.forKernel());
            source = new JarPluginSource(paths, logs.forKernel());
            host = new KernelHost(paths, instance, store, config, source, logs, ui, onClosed);
            try {
                host.reportStartup(host.mount(config), notifyUser);
            } finally {
                host.mounted.complete(null);
            }
            return Optional.of(host);
        } catch (IOException | RuntimeException failure) {
            if (host != null) {
                host.log.error("启动 Polypet 失败", failure);
                host.requestExit(Optional.of("Polypet 无法启动：" + failure.getMessage()));
                return Optional.of(host);
            }
            try {
                if (source != null) {
                    source.close();
                }
            } finally {
                try {
                    instance.close();
                } catch (IOException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            throw failure;
        }
    }

    private List<String> mount(AppConfig config) {
        kernel.provideHostService(LoaderService.KEY, loader).join();
        kernel.provideHostService(AppService.KEY, this).join();
        List<String> rejected = new ArrayList<>();
        for (AppConfig.Entry entry : config.entries()) {
            if (exiting.get()) {
                break;
            }
            try {
                EntryInfo mountedEntry = kernel.mount(
                        new KernelEntry(entry.id(), entry.plugin(), entry.config(), !entry.disabled())).join();
                if (mountedEntry.status() == EntryStatus.FAILED && mountedEntry.packageId().isEmpty()) {
                    // 缺清单时内核仍发布故障快照，但该条目没有自己的日志器。
                    log.error("无法挂载配置条目 " + entry.id() + "：" + mountedEntry.failureReason(), null);
                }
            } catch (IllegalArgumentException | CompletionException failure) {
                Throwable cause = failure instanceof CompletionException completion ? completion.getCause() : failure;
                rejected.add(entry.id() + "（" + cause.getMessage() + "）");
                log.error("无法挂载配置条目 " + entry.id(), cause);
            }
        }
        return rejected;
    }

    private void reportStartup(List<String> rejected, Consumer<String> notifyUser) {
        if (exiting.get()) {
            return;
        }
        List<EntryInfo> entries = loader.entries();
        if (entries.stream().noneMatch(entry -> entry.status() == EntryStatus.ACTIVE)) {
            List<String> reasons = new ArrayList<>(rejected);
            for (EntryInfo entry : entries) {
                String reason = switch (entry.status()) {
                    case FAILED -> entry.failureReason();
                    case PENDING -> "等待服务：" + String.join("、", entry.missingServices());
                    case DISABLED -> "已停用";
                    case ACTIVE -> throw new IllegalStateException("运行中的条目不应出现在启动故障提示");
                };
                reasons.add(entry.id() + "（" + reason + "）");
            }
            String details = reasons.isEmpty() ? "配置未包含插件条目。" : String.join("\n", reasons);
            requestExit(Optional.of("没有可运行的插件条目，Polypet 将退出。请检查 polypet.json 和 plugins/。\n" + details));
        } else if (!rejected.isEmpty()) {
            notifyUser.accept("部分配置条目无法挂载：\n" + String.join("\n", rejected));
        }
    }

    @Override
    public Path homeDir() {
        return paths.homeDir();
    }

    @Override
    public void exit() {
        requestExit(Optional.empty());
    }

    private void requestExit(Optional<String> diagnostic) {
        if (exiting.compareAndSet(false, true)) {
            Thread.ofPlatform().name("polypet-exit").start(() -> shutdown(diagnostic));
        }
    }

    private void shutdown(Optional<String> diagnostic) {
        try {
            mounted.join();
            loader.close();
            kernel.shutdown().join();
        } catch (RuntimeException failure) {
            log.error("停止内核失败", failure);
        } finally {
            try {
                // 排在插件的 JavaFX 清理之后，再关闭 JAR 和实例锁。
                var cleanupComplete = new CompletableFuture<Void>();
                ui.accept(() -> cleanupComplete.complete(null));
                cleanupComplete.orTimeout(10, TimeUnit.SECONDS).join();
            } catch (RuntimeException failure) {
                log.error("等待界面清理失败", failure);
            } finally {
                try (instance) {
                    source.close();
                } catch (IOException failure) {
                    log.error("释放单实例锁失败", failure);
                } finally {
                    onClosed.accept(diagnostic);
                }
            }
        }
    }
}
