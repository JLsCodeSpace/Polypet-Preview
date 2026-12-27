package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/** 一条配置对应的生命周期。每次启动取得自己的 Context 和服务绑定。 */
final class Fiber {
    private final Kernel kernel;
    private final PluginSource source;
    private final KernelEntry entry;
    private final Path directory;
    private PluginSource.Definition definition;
    private List<String> dependencies = List.of();
    private FiberState state;
    private PluginContext context;
    private Map<String, ServiceRegistry.Registration> bindings = Map.of();
    private String failureReason = "";

    Fiber(Kernel kernel, PluginSource source, KernelEntry entry, Path directory) {
        this.kernel = kernel;
        this.source = source;
        this.entry = entry;
        this.directory = directory;
        this.state = initialState(entry.enabled());
    }

    String id() {
        return entry.id();
    }

    boolean essential() {
        return definition != null && definition.essential();
    }

    boolean isDisabled() {
        return state == FiberState.DISPOSED;
    }

    /** 一个服务只能有一个提供方，所以清单声明了同一服务的两个条目不能同时启用。 */
    boolean competesWith(Fiber other) {
        return other != this && !Collections.disjoint(provides(), other.provides());
    }

    private List<String> provides() {
        return definition == null ? List.of() : definition.provides();
    }

    List<String> dependencies() {
        return dependencies;
    }

    List<String> missingServices(Map<String, ServiceRegistry.Registration> services) {
        return definition == null ? List.of()
                : definition.inject().stream().filter(name -> !services.containsKey(name)).toList();
    }

    boolean hasBindings(Map<String, ServiceRegistry.Registration> services) {
        return dependencies.stream().allMatch(name -> bindings.get(name) == services.get(name));
    }

    boolean isBoundTo(String provider) {
        return state == FiberState.ACTIVE && bindings.values().stream().anyMatch(binding -> provider.equals(binding.owner()));
    }

    boolean hasDependencyCycle(Map<String, ServiceRegistry.Registration> services) {
        return kernel.hasDependencyCycle(this, services);
    }

    boolean refresh(Map<String, ServiceRegistry.Registration> services) {
        return state.onServicesChanged(this, services);
    }

    boolean startIfReady(Map<String, ServiceRegistry.Registration> services) {
        return state.startIfReady(this, services);
    }

    void dependencyLost() {
        state.onServiceLost(this);
    }

    void setEnabled(boolean enabled) {
        if (enabled) {
            state.onEnable(this);
        } else {
            state.onDisable(this);
        }
    }

    void transition(FiberState next) {
        state = next;
        state.enter(this);
    }

    void prepareStart() {
        transition(initialState(true));
    }

    private FiberState initialState(boolean enabled) {
        if (definition == null) {
            try {
                definition = Objects.requireNonNull(source.describe(entry.pluginId()), "插件清单");
            } catch (IllegalArgumentException missing) {
                if (!enabled) {
                    return FiberState.DISPOSED;
                }
                failureReason = "找不到插件 " + entry.pluginId();
                return FiberState.FAILED;
            }
            dependencies = Stream.concat(definition.inject().stream(), definition.optional().stream()).toList();
        }
        return enabled ? FiberState.PENDING : FiberState.DISPOSED;
    }

    @SuppressWarnings("unchecked")
    void apply(Map<String, ServiceRegistry.Registration> services) {
        Map<String, ServiceRegistry.Registration> selected = new HashMap<>();
        for (String name : dependencies) {
            if (services.containsKey(name)) {
                selected.put(name, services.get(name));
            }
        }
        bindings = Map.copyOf(selected);
        try {
            context = new PluginContext(kernel, null, definition, id(), id(), directory, bindings, this::failCurrent);
            Plugin<Object> plugin = (Plugin<Object>) Objects.requireNonNull(source.instantiate(entry.pluginId()), "插件实例");
            Object config = source.resolveConfig(plugin, entry.config());
            plugin.apply(context, config);
            context.activate();
        } catch (Throwable error) {
            kernel.recordError(id(), definition, context, "启动插件失败", error);
            String details = error.getMessage();
            fail("启动插件失败（" + (details == null || details.isBlank() ? error.getClass().getSimpleName() : details) + "）");
            return;
        }
        state.onStarted(this);
    }

    private void failCurrent(PluginContext run, String reason) {
        if (context == run) {
            fail(reason);
        }
    }

    void failDependencyCycle() {
        String reason = "检测到循环服务依赖，无法重新绑定插件";
        context.logger().error(reason, new IllegalStateException(reason));
        fail(reason);
    }

    private void fail(String reason) {
        failureReason = reason;
        state.onError(this);
    }

    void release() {
        if (context != null) {
            context.stopAccepting();
            kernel.stopDependents(id());
            context.close();
            context = null;
        }
        bindings = Map.of();
    }

    EntryInfo snapshot(Map<String, ServiceRegistry.Registration> services) {
        EntryStatus status = state.status();
        String packageId = definition == null ? "" : definition.packageInfo().id();
        String description = definition == null ? "" : definition.description();
        boolean stopped = status == EntryStatus.PENDING || status == EntryStatus.DISABLED;
        return new EntryInfo(id(), entry.pluginId(), packageId, description, essential(), provides(), status,
                stopped ? missingServices(services) : List.of(),
                status == EntryStatus.FAILED ? failureReason : "");
    }
}
