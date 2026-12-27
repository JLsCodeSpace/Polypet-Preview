package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.*;

/** 注册表不持有窗口。只把当前有效的身份快照交给界面，避免排队回调重新创建旧内容。 */
final class OverlayRegistry {
    private final AtomicLong ids = new AtomicLong();
    private final Set<OverlaySession> owners = new HashSet<>();
    private final Set<OverlayEntry> entries = new LinkedHashSet<>();
    private final NoticeQueue queue;
    private final Runnable request;
    private final Logger log;
    private final Runnable warn;
    private boolean closed;

    OverlayRegistry(Runnable request, Logger log, LongSupplier clock) {
        this(request, log, clock, () -> {});
    }

    OverlayRegistry(Runnable request, Logger log, LongSupplier clock, Runnable warn) {
        this.request = request;
        this.log = log;
        this.warn = warn;
        this.queue = new NoticeQueue(clock);
    }

    synchronized OverlayScope open(String id, Consumer<Runnable> ui) {
        if (Objects.requireNonNull(id).isBlank()) throw new IllegalArgumentException("条目 ID 为空");
        var session = new OverlaySession(this, id, Objects.requireNonNull(ui));
        if (closed) session.dispose();
        else owners.add(session);
        return session;
    }

    long next() { return ids.incrementAndGet(); }
    void request() { request.run(); }
    synchronized void close(OverlaySession session) { owners.remove(session); }

    synchronized void add(OverlayEntry e) {
        entries.add(e);
        if (e.value() instanceof Notice n) queue.offer(e, n);
    }

    synchronized void discard(OverlayEntry e) {
        entries.remove(e);
        queue.remove(e);
        e.release();
    }

    synchronized List<OverlayEntry> snapshot() { return List.copyOf(entries); }
    synchronized OverlayEntry nextNotice() { return queue.first(); }
    synchronized long tick(OverlayEntry hovered) { return queue.tick(hovered); }

    void failed(String owner, OverlayEntry e, Throwable cause) {
        boolean notify = e.value() != null && !(e.value() instanceof Notice);
        e.dispose();
        log.error("已关闭无法展示的浮层（" + owner + "，" + cause.getClass().getSimpleName() + "）", null);
        if (notify) warn.run();
    }

    synchronized void close() {
        closed = true;
        List.copyOf(owners).forEach(OverlaySession::dispose);
    }
}
