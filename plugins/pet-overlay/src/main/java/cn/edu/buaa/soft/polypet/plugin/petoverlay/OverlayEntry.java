package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import java.util.*;
import java.util.function.Consumer;

/** 每个句柄对应一次注册，排队任务只凭此身份访问内容。撤销时同步切断贡献者引用。 */
class OverlayEntry implements OverlayHandle {
    private final String key;
    private final long serial;
    private final Set<Consumer<OverlayState>> listeners = new LinkedHashSet<>();
    private volatile OverlayState state = OverlayState.PENDING;
    private volatile boolean hidden;
    private volatile Object value;
    private volatile OverlaySession owner;
    private volatile long revision;
    private int merged = 1;

    OverlayEntry(OverlaySession owner, String key, long serial, Object value) {
        this.owner = owner;
        this.key = key;
        this.serial = serial;
        this.value = value;
    }

    long id() { return serial; }
    String key() { return key; }
    Object value() { return value; }
    boolean hidden() { return hidden; }
    long revision() { return revision; }
    int merged() { return merged; }
    void mergeFrom(OverlayEntry other) { merged = other.merged + 1; }

    @Override public OverlayState state() { return state; }

    @Override public Disposable onStateChanged(Consumer<OverlayState> listener) {
        Objects.requireNonNull(listener);
        OverlayState initial;
        synchronized (this) {
            if (owner == null) return () -> {};
            listeners.add(listener);
            initial = state;
        }
        send(listener, initial);
        return () -> { synchronized (this) { listeners.remove(listener); } };
    }

    private void send(Consumer<OverlayState> listener, OverlayState next) {
        dispatch(() -> {
            synchronized (this) {
                if (!listeners.contains(listener)) return;
            }
            listener.accept(next);
        });
    }

    void dispatch(Runnable task) {
        OverlaySession session = owner;
        if (session != null) session.dispatch(this, task);
    }

    void transition(OverlayState next) {
        List<Consumer<OverlayState>> copy;
        synchronized (this) {
            if (owner == null || state == next) return;
            state = next;
            copy = List.copyOf(listeners);
        }
        // 不在句柄锁中调用贡献者。它可以立即撤销自己或重新注册同名卡片。
        for (var listener : copy) send(listener, next);
    }

    void changed() {
        OverlaySession session = owner;
        if (session != null) session.request();
    }

    @Override public void hide() { hidden = true; changed(); }
    @Override public void show() { hidden = false; changed(); }

    @Override public void dispose() {
        OverlaySession session = owner;
        if (session != null) session.remove(this);
    }

    synchronized void release() {
        state = OverlayState.DISPOSED;
        owner = null;
        value = null;
        listeners.clear();
    }

    void replace(OverlayStatus status) {
        synchronized (this) {
            if (owner == null || value.equals(status)) return;
            value = Objects.requireNonNull(status);
        }
        changed();
    }

    void invalidate() {
        synchronized (this) { revision++; }
        transition(OverlayState.PENDING);
        changed();
    }

    static final class Status extends OverlayEntry implements StatusHandle {
        Status(OverlaySession owner, String key, long serial, OverlayStatus value) {
            super(owner, key, serial, value);
        }
        @Override public void update(OverlayStatus status) { replace(status); }
    }

    static final class Card extends OverlayEntry implements CardHandle {
        private volatile boolean collapsed, follow;
        Card(OverlaySession owner, String key, long serial, CardSpec value) {
            super(owner, key, serial, value);
            follow = value.follow();
        }

        @Override public void collapse() { collapsed = true; changed(); }
        @Override public void expand() { collapsed = false; show(); }
        @Override public void follow() { follow = true; changed(); }
        @Override public void pin() { follow = false; changed(); }
        @Override public boolean following() { return follow; }
        @Override public void refresh() { invalidate(); }
        boolean collapsed() { return collapsed; }
    }
}
