package cn.edu.buaa.soft.polypet.kernel.startup;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.service.loader.EnableResult;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;
import cn.edu.buaa.soft.polypet.kernel.Kernel;
import cn.edu.buaa.soft.polypet.kernel.config.AppConfig;
import cn.edu.buaa.soft.polypet.kernel.config.ConfigStore;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 对接插件中心的 LoaderService。查询和启停委托给 Kernel，保存委托给 ConfigStore。
 *
 * <p>依赖倒转与接口隔离：界面依赖 API 的快照和启停契约，存储和生命周期保留在内核。
 */
final class HostLoaderService implements LoaderService, AutoCloseable {

    private final Kernel kernel;
    private final ConfigStore store;
    private final List<PackageInfo> packages;
    private final Logger log;
    private final ExecutorService changes = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("polypet-config").factory());
    private AppConfig config;
    private AppConfig savedConfig;

    HostLoaderService(Kernel kernel, ConfigStore store, AppConfig config, List<PackageInfo> packages, Logger log) {
        this.kernel = kernel;
        this.store = store;
        this.config = config;
        this.savedConfig = config;
        this.packages = List.copyOf(packages);
        this.log = log;
    }

    @Override
    public List<PackageInfo> packages() {
        return packages;
    }

    @Override
    public List<EntryInfo> entries() {
        return kernel.entries();
    }

    @Override
    public void setEnabled(String entryId, boolean enabled) {
        setEnabledAsync(entryId, enabled);
    }

    @Override
    public CompletionStage<EnableResult> setEnabledAsync(String entryId, boolean enabled) {
        Objects.requireNonNull(entryId, "条目 id");
        EntryInfo entry = entries().stream().filter(candidate -> candidate.id().equals(entryId))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("没有这个条目：" + entryId));
        if (entry.essential() && !enabled) {
            throw new IllegalStateException("不能停用必需条目：" + entryId);
        }
        return CompletableFuture.supplyAsync(() -> applyEnabled(entryId, enabled), changes).minimalCompletionStage();
    }

    private EnableResult applyEnabled(String entryId, boolean enabled) {
        EntryInfo entry;
        try {
            AppConfig updated = config.withDisabled(entryId, !enabled);
            entry = kernel.setEnabled(entryId, enabled).join();
            // 启用一个条目可能连带停用提供同一服务的条目，所以按内核的实际状态同步整份配置，再一次保存。
            for (EntryInfo current : kernel.entries()) {
                updated = updated.withDisabled(current.id(), current.status() == EntryStatus.DISABLED);
            }
            config = updated;
        } catch (RuntimeException error) {
            Throwable cause = error instanceof CompletionException completion ? completion.getCause() : error;
            log.error("更新插件条目失败：" + entryId, cause);
            throw error;
        }
        try {
            if (config != savedConfig) {
                store.save(config);
                savedConfig = config;
            }
            return new EnableResult(entry, true);
        } catch (IOException | RuntimeException error) {
            log.error("保存插件条目失败：" + entryId, error);
            return new EnableResult(entry, false);
        }
    }

    @Override
    public void close() {
        changes.close();
    }
}
