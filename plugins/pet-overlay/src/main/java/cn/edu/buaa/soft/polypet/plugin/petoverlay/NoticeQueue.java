package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import java.util.*;
import java.util.function.LongSupplier;

/** 单调毫秒时钟。排队有独立上限，只有完整显示且鼠标离开时才扣除展示时间。 */
final class NoticeQueue {
    private static final int LIMIT = 32;
    private static final long MAX_WAIT = 30_000;
    private final Map<OverlayEntry, Clock> notices = new LinkedHashMap<>();
    private final LongSupplier time;

    NoticeQueue(LongSupplier time) { this.time = time; }

    private static final class Clock {
        private long last, left, waiting;
        private boolean visible, hover;

        Clock(long now, long lifetime) {
            last = now;
            left = lifetime;
        }

        long tick(long now, boolean shown, boolean hovered) {
            long elapsed = Math.max(0, now - last);
            if (!visible) waiting += elapsed;
            else if (!hover) left -= elapsed;
            last = now;
            visible = shown;
            hover = hovered;
            if (waiting >= MAX_WAIT || left <= 0) return 0;
            if (!visible) return MAX_WAIT - waiting;
            return hover ? Long.MAX_VALUE : left;
        }
    }

    void offer(OverlayEntry e, Notice notice) {
        notices.put(e, new Clock(time.getAsLong(), Math.max(1, notice.timeout().toMillis())));
        if (notices.size() > LIMIT) {
            notices.keySet().stream().filter(n -> n.state() != OverlayState.VISIBLE)
                    .min(Comparator.comparingInt(NoticeQueue::priority).thenComparingLong(OverlayEntry::id))
                    .orElse(e).dispose();
        }
    }

    static int priority(OverlayEntry e) {
        return e.value() instanceof Notice n ? n.level().ordinal() : -1;
    }

    void remove(OverlayEntry e) { notices.remove(e); }

    OverlayEntry first() {
        return notices.keySet().stream().filter(e -> !e.hidden())
                .max(Comparator.comparingInt(NoticeQueue::priority).thenComparingLong(e -> -e.id()))
                .orElse(null);
    }

    long tick(OverlayEntry hovered) {
        long now = time.getAsLong(), next = Long.MAX_VALUE;
        for (var e : List.copyOf(notices.keySet())) {
            Clock clock = notices.get(e);
            if (clock == null) continue;
            long delay = clock.tick(now, e.state() == OverlayState.VISIBLE, hovered == e);
            if (delay <= 0) e.dispose();
            else next = Math.min(next, delay);
        }
        return next;
    }
}
