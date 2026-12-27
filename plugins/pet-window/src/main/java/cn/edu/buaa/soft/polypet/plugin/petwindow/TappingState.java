package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;

import java.time.Duration;

/**
 * 敲击中：每次按下换另一只鳍按下，全部松开后两只鳍都抬起（{@code tap-ready}），一段时间没有输入就回到待机。
 *
 * <p>输入源停用或钩子失效时可能收不到松开，所以按下太久也会自动抬起（{@code InputSource} 要求消费方有超时兜底）。
 *
 * @param clips 各动作的时间轴
 * @param side  最近一次按下的是哪只鳍
 * @param down  这只鳍是否还按着
 * @param since 最近一次按下或抬起的时刻
 */
record TappingState(Clips clips, Side side, boolean down, long since) implements BodyState {

    /** 按下后迟迟收不到松开，就在这么久之后自动抬起。 */
    static final Duration HOLD_TIMEOUT = Duration.ofSeconds(2);
    /** 抬起后这么久没有新的按下，就回到待机。 */
    static final Duration READY_LINGER = Duration.ofMillis(1500);

    /** 画面上的哪一侧（观看者的左右，与角色包的 {@code tap-left}、{@code tap-right} 一致）。 */
    enum Side {
        LEFT, RIGHT;

        Side other() {
            return this == LEFT ? RIGHT : LEFT;
        }
    }

    /** 从别的状态开始敲击：先按下左侧的鳍。 */
    static TappingState firstTap(Clips clips, long now) {
        return new TappingState(clips, Side.LEFT, true, now);
    }

    @Override
    public String action() {
        if (!down) {
            return CharacterPack.TAP_READY;
        }
        return side == Side.LEFT ? CharacterPack.TAP_LEFT : CharacterPack.TAP_RIGHT;
    }

    @Override
    public BodyState onTap(long now) {
        return new TappingState(clips, side.other(), true, now);
    }

    @Override
    public BodyState onRelease(boolean allUp, long now) {
        return allUp && down ? new TappingState(clips, side, false, now) : this;
    }

    @Override
    public BodyState onTick(long now) {
        long elapsed = now - since;
        if (down && elapsed >= HOLD_TIMEOUT.toNanos()) {
            return new TappingState(clips, side, false, now);
        }
        if (!down && elapsed >= READY_LINGER.toNanos()) {
            return new IdleState(clips, now);
        }
        return this;
    }
}
