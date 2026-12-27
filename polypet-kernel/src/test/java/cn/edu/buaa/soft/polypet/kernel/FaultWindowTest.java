package cn.edu.buaa.soft.polypet.kernel;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FaultWindowTest {
    @Test
    void oldFailuresExpireAndOnlyOneFaultIsTriggered() {
        var now = new AtomicLong();
        var window = new FaultWindow(now::get);
        assertFalse(window.recordFailure());
        now.set(Duration.ofSeconds(1).toNanos());
        assertFalse(window.recordFailure());
        now.set(Duration.ofSeconds(11).toNanos());
        assertFalse(window.recordFailure());
        assertTrue(window.recordFailure());
        assertFalse(window.recordFailure());
    }

    @Test
    void aSuccessfulCallbackBreaksTheFailureSequence() {
        var window = new FaultWindow(() -> 0);
        assertFalse(window.recordFailure());
        assertFalse(window.recordFailure());
        window.recordSuccess();
        assertFalse(window.recordFailure());
        assertFalse(window.recordFailure());
        assertTrue(window.recordFailure());
    }
}
