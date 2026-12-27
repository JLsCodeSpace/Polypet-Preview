package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import java.util.*;
import java.util.function.Consumer;

/** 同一个 entryId 的两次启用使用不同对象。只在注册表锁内修改所有权。 */
final class OverlaySession implements OverlayScope {
    private final Map<String, OverlayEntry> entries = new LinkedHashMap<>();
    private final OverlayRegistry registry;
    private final String id;
    private volatile Consumer<Runnable> ui;

    OverlaySession(OverlayRegistry registry, String id, Consumer<Runnable> ui) {
        this.registry = registry;
        this.id = id;
        this.ui = ui;
    }

    @Override public OverlayHandle showNotice(String key, Notice notice) {
        return put(new OverlayEntry(this, key, registry.next(), Objects.requireNonNull(notice)));
    }

    @Override public StatusHandle showStatus(String key, OverlayStatus status) {
        return put(new OverlayEntry.Status(this, key, registry.next(), Objects.requireNonNull(status)));
    }

    @Override public CardHandle showCard(String key, CardSpec card) {
        return put(new OverlayEntry.Card(this, key, registry.next(), Objects.requireNonNull(card)));
    }

    private <E extends OverlayEntry> E put(E entry) {
        if (Objects.requireNonNull(entry.key()).isBlank()) throw new IllegalArgumentException("展示 ID 为空");
        synchronized (registry) {
            if (ui == null) {
                entry.release();
                return entry;
            }
            if (entry.value() instanceof Notice n && !n.mergeKey().isBlank()) {
                for (var old : List.copyOf(entries.values())) {
                    if (old.value() instanceof Notice before && before.mergeKey().equals(n.mergeKey())) {
                        entry.mergeFrom(old);
                        remove(old);
                    }
                }
            }
            OverlayEntry old = entries.put(entry.key(), entry);
            if (old != null) registry.discard(old);
            registry.add(entry);
        }
        request();
        return entry;
    }

    void request() { registry.request(); }

    void dispatch(OverlayEntry entry, Runnable task) {
        Consumer<Runnable> submit = ui;
        if (submit == null) return;
        try {
            submit.accept(() -> {
                if (entry.state() == OverlayState.DISPOSED) return;
                try {
                    task.run();
                } catch (RuntimeException | LinkageError failure) {
                    registry.failed(id, entry, failure);
                }
            });
        } catch (RuntimeException failure) {
            registry.failed(id, entry, failure);
        }
    }

    void remove(OverlayEntry entry) {
        synchronized (registry) {
            if (!entries.remove(entry.key(), entry)) return;
            registry.discard(entry);
        }
        request();
    }

    @Override public void dispose() {
        synchronized (registry) {
            ui = null;
            entries.values().forEach(registry::discard);
            entries.clear();
            registry.close(this);
        }
        request();
    }
}
