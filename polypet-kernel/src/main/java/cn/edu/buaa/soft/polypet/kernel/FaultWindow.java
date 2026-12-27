package cn.edu.buaa.soft.polypet.kernel;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;

/** 统计同一次启动期间十秒内连续的回调故障，只触发一次停用。 */
final class FaultWindow {
    private static final long WINDOW_NANOS = Duration.ofSeconds(10).toNanos();
    private static final int FAILURE_LIMIT = 3;

    private final LongSupplier nanoTime;
    private final Deque<Long> failures = new ArrayDeque<>(FAILURE_LIMIT);
    private boolean tripped;

    FaultWindow(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    synchronized boolean recordFailure() {
        if (tripped) {
            return false;
        }
        long now = nanoTime.getAsLong();
        while (!failures.isEmpty() && now - failures.getFirst() > WINDOW_NANOS) {
            failures.removeFirst();
        }
        failures.addLast(now);
        tripped = failures.size() == FAILURE_LIMIT;
        return tripped;
    }

    synchronized void recordSuccess() {
        failures.clear();
    }
}
