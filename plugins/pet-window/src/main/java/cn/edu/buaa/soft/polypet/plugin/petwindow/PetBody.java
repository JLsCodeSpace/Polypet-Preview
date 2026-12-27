package cn.edu.buaa.soft.polypet.plugin.petwindow;

import java.util.Objects;

/**
 * 桌宠的"身体"：持有当前的 {@link BodyState} 和 {@link Blinker}，把输入、拖动、表情交给状态处理，
 * 再组合出此刻的 {@link Pose}。
 *
 * <p>它不认识窗口和图片，调用方把时间传进来，所以能脱离 JavaFX、不用真的等待就测试。
 * 只在 JavaFX 线程上使用，不需要同步。
 */
final class PetBody {

    private final Blinker blinker;
    private BodyState state;

    PetBody(Clips clips, Blinker blinker, long now) {
        this.blinker = Objects.requireNonNull(blinker, "眨眼");
        this.state = new IdleState(Objects.requireNonNull(clips, "时间轴"), now);
    }

    /** 按下一个键或鼠标键。 */
    void tap(long now) {
        state = state.onTap(now);
    }

    /**
     * 松开一个键。
     *
     * @param allUp 是否已全部松开
     */
    void release(boolean allUp, long now) {
        state = state.onRelease(allUp, now);
    }

    /**
     * 播放一次动作。
     *
     * @throws IllegalArgumentException 角色包没有这个动作
     */
    boolean play(String action, long now) {
        state.clips().get(action);
        BodyState next = state.onPlay(action, now);
        boolean started = next != state;
        state = next;
        return started;
    }

    /** 开始拖动。 */
    void dragStarted(long now) {
        state = state.onDragStart(now);
    }

    /** 拖动结束。 */
    void dragEnded(long now) {
        state = state.onDragEnd(now);
    }

    void hold(String action, long now) {
        state.clips().get(action);
        state = state.onHold(action, now);
    }

    void endHold(long now) {
        state = state.onHoldEnd(now);
    }

    boolean isPlaying(String action) {
        return state.action().equals(action);
    }

    /** 把时间推进到 {@code now}，返回此刻的样子。 */
    Pose pose(long now) {
        state = state.onTick(now);
        boolean blinking = blinker.closedAt(now);
        return new Pose(state.action(), state.frame(now), state.allowsBlink() && blinking);
    }
}
