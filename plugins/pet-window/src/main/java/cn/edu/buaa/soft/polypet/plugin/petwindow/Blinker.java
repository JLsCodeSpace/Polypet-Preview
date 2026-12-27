package cn.edu.buaa.soft.polypet.plugin.petwindow;

import java.time.Duration;
import java.util.random.RandomGenerator;

/**
 * 眨眼：独立于身体状态的第二个小状态机，只有睁眼和闭眼两种状态。
 *
 * <p>每次睁眼后随机等待 {@link #MIN_GAP} 到 {@link #MAX_GAP}，再闭眼 {@link #CLOSED}，所以眨眼的时机不固定。
 * 随机数来源由构造参数给出，测试时可以固定。时间是与 {@link System#nanoTime()} 同源的纳秒数。
 * 只在 JavaFX 线程上使用，不需要同步。
 */
final class Blinker {

    /** 两次眨眼之间最短的间隔。 */
    static final Duration MIN_GAP = Duration.ofSeconds(2);
    /** 两次眨眼之间最长的间隔。 */
    static final Duration MAX_GAP = Duration.ofSeconds(6);
    /** 每次闭眼持续的时间。 */
    static final Duration CLOSED = Duration.ofMillis(150);

    private final RandomGenerator random;
    private long closeAt;
    private long openAt;
    private boolean closed;

    Blinker(RandomGenerator random, long now) {
        this.random = random;
        scheduleAfter(now);
    }

    /**
     * 把时间推进到 {@code now}，返回此刻眼睛是否闭着。
     *
     * <p>错过太久的眨眼（例如电脑刚从睡眠中恢复）直接跳过，不会补一次迟到的闭眼。
     */
    boolean closedAt(long now) {
        if (closed && now >= openAt) {
            closed = false;
            scheduleAfter(now);
        }
        if (!closed && now >= closeAt) {
            openAt = closeAt + CLOSED.toNanos();
            closed = now < openAt;
            if (!closed) {
                scheduleAfter(now);
            }
        }
        return closed;
    }

    private void scheduleAfter(long now) {
        closeAt = now + random.nextLong(MIN_GAP.toNanos(), MAX_GAP.toNanos() + 1);
    }
}
