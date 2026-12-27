package cn.edu.buaa.soft.polypet.plugin.petwindow;

import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlinkerTest {

    private static final long GAP = Blinker.MIN_GAP.toNanos();
    private static final long CLOSED = Blinker.CLOSED.toNanos();

    @Test
    void closesAfterTheGapAndReopensAfterTheBlink() {
        Blinker blinker = new Blinker(FixedRandom.MINIMUM, 0);

        assertFalse(blinker.closedAt(GAP - 1));
        assertTrue(blinker.closedAt(GAP));
        assertTrue(blinker.closedAt(GAP + CLOSED - 1));
        assertFalse(blinker.closedAt(GAP + CLOSED));
        assertTrue(blinker.closedAt(GAP + CLOSED + GAP), "睁眼后重新计时");
    }

    @Test
    void blinkMissedWhileAsleepIsSkippedNotShownLate() {
        Blinker blinker = new Blinker(FixedRandom.MINIMUM, 0);
        long wake = 10 * GAP;

        assertFalse(blinker.closedAt(wake));
        assertFalse(blinker.closedAt(wake + GAP - 1));
        assertTrue(blinker.closedAt(wake + GAP));
    }

    @Test
    void gapsStayWithinTheConfiguredRange() {
        Blinker blinker = new Blinker(new SplittableRandom(42), 0);
        long step = CLOSED / 3;
        long lastOpen = 0;
        boolean wasClosed = false;
        for (long now = 0; now < 120 * GAP; now += step) {
            boolean closed = blinker.closedAt(now);
            if (closed && !wasClosed) {
                long gap = now - lastOpen;
                assertTrue(gap >= GAP - step && gap <= Blinker.MAX_GAP.toNanos() + step, "间隔 " + gap);
            }
            if (!closed && wasClosed) {
                lastOpen = now;
            }
            wasClosed = closed;
        }
    }
}
