package cn.edu.buaa.soft.polypet.plugin.petwindow;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClipTest {

    private static final long MS = Duration.ofMillis(1).toNanos();

    private final Clip clip = new Clip(List.of(Duration.ofMillis(100), Duration.ofMillis(300)));

    @Test
    void picksTheFrameShowingAtThatMoment() {
        assertEquals(400 * MS, clip.length());
        assertEquals(0, clip.frameAt(0));
        assertEquals(0, clip.frameAt(100 * MS - 1));
        assertEquals(1, clip.frameAt(100 * MS));
        assertEquals(1, clip.frameAt(400 * MS - 1));
    }

    @Test
    void wrapsAroundAfterTheEndAndTreatsNegativeTimeAsStart() {
        assertEquals(0, clip.frameAt(400 * MS));
        assertEquals(1, clip.frameAt(4_000 * MS + 150 * MS));
        assertEquals(0, clip.frameAt(-5));
    }

    @Test
    void singleFrameIsAlwaysFrameZero() {
        Clip still = new Clip(List.of(Duration.ofMillis(50)));
        assertEquals(0, still.frameAt(0));
        assertEquals(0, still.frameAt(Long.MAX_VALUE));
    }

    @Test
    void rejectsEmptyOrNonPositiveDurations() {
        assertThrows(IllegalArgumentException.class, () -> new Clip(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new Clip(List.of(Duration.ZERO)));
        assertThrows(IllegalArgumentException.class, () -> new Clip(List.of(Duration.ofMillis(-1))));
    }

    @Test
    void clipsRejectUnknownActions() {
        Clips clips = Clips.of(new FakePack());
        assertEquals(300 * MS, clips.get("wave").length());
        assertThrows(IllegalArgumentException.class, () -> clips.get("dance"));
        assertThrows(IllegalArgumentException.class, () -> clips.get(null));
    }
}
