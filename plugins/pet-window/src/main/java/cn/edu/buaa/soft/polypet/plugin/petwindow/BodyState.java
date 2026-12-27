package cn.edu.buaa.soft.polypet.plugin.petwindow;

/**
 * 桌宠身体此刻在做什么（状态模式）。
 *
 * <p>每个状态只回答"发生某件事之后变成哪个状态"，{@link PetBody} 因此不必按状态类型写 {@code switch}，
 * 加一种状态也不用改别的状态。状态都是不可变的 record；时间是与 {@link System#nanoTime()} 同源的纳秒数。
 * 接口里的默认实现是最常见的转移，各状态只覆写与众不同的部分。
 */
sealed interface BodyState permits IdleState, TappingState, EmotingState, DraggedState, HeldPoseState {

    /** 各动作的时间轴，随状态一路传下去。 */
    Clips clips();

    /** 当前显示的动作名。 */
    String action();

    /** 当前动作从何时开始播放。 */
    long since();

    /** 此刻应显示的帧号。 */
    default int frame(long now) {
        return clips().get(action()).frameAt(now - since());
    }

    /** 通常允许叠加眨眼，保持姿势时需要固定最后一帧。 */
    default boolean allowsBlink() {
        return true;
    }

    /** 按下一个键或鼠标键：默认开始敲击。 */
    default BodyState onTap(long now) {
        return TappingState.firstTap(clips(), now);
    }

    /**
     * 松开一个键：默认不受影响。
     *
     * @param allUp 松开后是否已全部松开（{@code InputSignal.held() == 0}）
     */
    default BodyState onRelease(boolean allUp, long now) {
        return this;
    }

    /** 播放一次动作：默认打断当前的事，开始播放。 */
    default BodyState onPlay(String action, long now) {
        return new EmotingState(clips(), action, now);
    }

    /** 开始拖动。 */
    default BodyState onDragStart(long now) {
        return new DraggedState(clips(), now);
    }

    /** 拖动结束：默认不受影响。 */
    default BodyState onDragEnd(long now) {
        return this;
    }

    /** 播放一次指定姿势并保持末帧。 */
    default BodyState onHold(String action, long now) {
        return new HeldPoseState(clips(), action, now);
    }

    /** 结束保持姿势。 */
    default BodyState onHoldEnd(long now) {
        return this;
    }

    /** 时间推进到 {@code now}：默认不变。 */
    default BodyState onTick(long now) {
        return this;
    }
}
