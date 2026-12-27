package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PetBodyTest {

    private static final long START = 1_000_000_000L;

    private final PetBody body = new PetBody(Clips.of(new FakePack()), new Blinker(FixedRandom.MINIMUM, START), START);

    @Test
    void idleLoopsThroughItsFrames() {
        assertPose(CharacterPack.IDLE, 0, at(0));
        assertPose(CharacterPack.IDLE, 1, at(100));
        assertPose(CharacterPack.IDLE, 0, at(200));
    }

    @Test
    void tapsAlternateFinsAndFullReleaseLiftsThem() {
        body.tap(at(0));
        assertEquals(CharacterPack.TAP_LEFT, body.pose(at(0)).action());
        body.tap(at(10));
        assertEquals(CharacterPack.TAP_RIGHT, body.pose(at(10)).action());
        body.release(false, at(20));
        assertEquals(CharacterPack.TAP_RIGHT, body.pose(at(20)).action(), "还有键按着，鳍不抬起");
        body.release(true, at(30));
        assertEquals(CharacterPack.TAP_READY, body.pose(at(30)).action());
        body.tap(at(40));
        assertEquals(CharacterPack.TAP_LEFT, body.pose(at(40)).action());
    }

    @Test
    void returnsToIdleAfterTypingStops() {
        body.tap(at(0));
        body.release(true, at(10));
        long linger = TappingState.READY_LINGER.toMillis();
        assertEquals(CharacterPack.TAP_READY, body.pose(at(10 + linger - 1)).action());
        assertEquals(CharacterPack.IDLE, body.pose(at(10 + linger)).action());
    }

    @Test
    void lostReleaseLiftsTheFinAfterTimeout() {
        body.tap(at(0));
        long hold = TappingState.HOLD_TIMEOUT.toMillis();
        assertEquals(CharacterPack.TAP_LEFT, body.pose(at(hold - 1)).action());
        assertEquals(CharacterPack.TAP_READY, body.pose(at(hold)).action());
        long linger = TappingState.READY_LINGER.toMillis();
        assertEquals(CharacterPack.IDLE, body.pose(at(hold + linger)).action());
    }

    @Test
    void playedActionRunsOnceThenReturnsToIdle() {
        body.play("wave", at(0));
        assertPose("wave", 0, at(0));
        assertPose("wave", 2, at(299));
        assertPose(CharacterPack.IDLE, 0, at(300));
    }

    @Test
    void tapInterruptsAPlayedAction() {
        body.play("wave", at(0));
        body.tap(at(50));
        assertEquals(CharacterPack.TAP_LEFT, body.pose(at(50)).action());
    }

    @Test
    void newPlayInterruptsTheCurrentOne() {
        body.play("wave", at(0));
        body.play("wave", at(250));
        assertPose("wave", 0, at(250));
        assertEquals("wave", body.pose(at(500)).action());
    }

    @Test
    void unknownActionIsRejectedWithoutChangingState() {
        assertThrows(IllegalArgumentException.class, () -> body.play("dance", at(0)));
        assertThrows(IllegalArgumentException.class, () -> body.play(null, at(0)));
        assertEquals(CharacterPack.IDLE, body.pose(at(0)).action());
    }

    @Test
    void draggedPetIgnoresTapsAndActionsUntilDropped() {
        body.tap(at(0));
        body.dragStarted(at(10));
        body.tap(at(20));
        body.play("wave", at(30));
        assertEquals(CharacterPack.IDLE, body.pose(at(40)).action());
        body.dragEnded(at(50));
        assertEquals(CharacterPack.IDLE, body.pose(at(60)).action());
        body.tap(at(70));
        assertEquals(CharacterPack.TAP_LEFT, body.pose(at(70)).action());
    }

    @Test
    void repeatedDragEventsAreHarmless() {
        body.dragEnded(at(0));
        body.dragStarted(at(10));
        body.dragStarted(at(20));
        body.dragEnded(at(30));
        body.dragEnded(at(40));
        assertEquals(CharacterPack.IDLE, body.pose(at(50)).action());
    }

    @Test
    void heldPoseFinishesOnceAndSurvivesRepeatedHoverAndTaps() {
        body.hold("wave", at(0));
        assertPose("wave", 0, at(0));
        body.hold("wave", at(150));
        body.tap(at(170));
        body.release(true, at(180));
        assertFalse(body.play("wave", at(190)));
        assertPose("wave", 2, at(200));
        assertPose("wave", 2, at(400));
        assertFalse(body.pose(at(Blinker.MIN_GAP.toMillis())).eyesClosed());
        body.endHold(at(9000));
        assertPose(CharacterPack.IDLE, 0, at(9000));
    }

    @Test
    void holdingCanEndBeforeTheFirstFrameElapsed() {
        body.hold("wave", at(0));
        body.endHold(at(1));
        body.endHold(at(2));
        assertPose(CharacterPack.IDLE, 0, at(2));
        body.play("wave", at(3));
        assertPose("wave", 0, at(3));
        assertPose(CharacterPack.IDLE, 0, at(303));
    }

    @Test
    void eyesCloseWhenTheBlinkerSaysSo() {
        long gap = Blinker.MIN_GAP.toMillis();
        assertFalse(body.pose(at(gap - 1)).eyesClosed());
        assertTrue(body.pose(at(gap)).eyesClosed());
        assertFalse(body.pose(at(gap + Blinker.CLOSED.toMillis())).eyesClosed());
    }

    private void assertPose(String action, int frame, long now) {
        Pose pose = body.pose(now);
        assertEquals(action, pose.action());
        assertEquals(frame, pose.frame());
    }

    private static long at(long millis) {
        return START + Duration.ofMillis(millis).toNanos();
    }
}
