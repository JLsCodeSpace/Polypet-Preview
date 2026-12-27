package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 开关背后的规则：关闭前记住开着的条目，整体开启时只恢复它们，而不是启用包里的全部条目。
 *
 * <p>只决定启停哪些条目，真正的请求交给 {@link Request} 发出，所以不依赖窗口，可以单独测试。只在 JavaFX 线程上使用。
 */
final class PackageSwitcher {

    /** 请求启停一个条目。启停是异步的，处理完后不论成败，都要在 JavaFX 线程上执行 {@code finished}。 */
    @FunctionalInterface
    interface Request {
        void send(EntryInfo entry, boolean enabled, Runnable finished);
    }

    private final PackageMemory memory;
    private final Request request;
    private final Map<String, Integer> unfinished = new HashMap<>();

    /**
     * @param memory  各包关闭前开着的条目
     * @param request 发出启停请求
     */
    PackageSwitcher(PackageMemory memory, Request request) {
        this.memory = Objects.requireNonNull(memory, "开启记录");
        this.request = Objects.requireNonNull(request, "启停请求");
    }

    /**
     * 整体开关。关闭时按当时的状态记录，用户特意关着的组件以后也不会被打开。
     * 条目是逐个启停的，这个包的请求全部处理完之前忽略新的点击，否则会把启停到一半的状态记下来。
     */
    void switchPackage(PackageSummary summary, boolean enabled) {
        if (unfinished.containsKey(summary.id())) {
            return;
        }
        if (enabled) {
            summary.toResume(memory.recall(summary.id())).forEach(entry -> send(summary, entry, true));
            return;
        }
        memory.remember(summary.id(), summary.switchedOnIds());
        summary.entries().stream().filter(PackageSummary::isOn).forEach(entry -> send(summary, entry, false));
    }

    /**
     * 单个条目的开关。用户可能正在逐个关掉整个包，所以把现在开着的排在最前，之前记下的接在后面：
     * 之后整体开启时都能恢复，提供同一服务的只取最前面那个，也就是最近用的。
     */
    void switchEntry(PackageSummary summary, EntryInfo entry, boolean enabled) {
        if (!enabled) {
            var recent = new LinkedHashSet<>(summary.switchedOnIds());
            recent.addAll(memory.recall(summary.id()));
            memory.remember(summary.id(), List.copyOf(recent));
        }
        send(summary, entry, enabled);
    }

    private void send(PackageSummary summary, EntryInfo entry, boolean enabled) {
        unfinished.merge(summary.id(), 1, Integer::sum);
        request.send(entry, enabled,
                () -> unfinished.computeIfPresent(summary.id(), (id, count) -> count == 1 ? null : count - 1));
    }
}
