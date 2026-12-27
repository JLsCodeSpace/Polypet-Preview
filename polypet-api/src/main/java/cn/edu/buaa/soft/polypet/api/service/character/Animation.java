package cn.edu.buaa.soft.polypet.api.service.character;

import java.util.List;

/**
 * 一个动作的帧序列。
 *
 * <p>眨眼与身体动作相互独立：{@code blinkFrames} 是与 {@code frames} 一一对应的闭眼版本，
 * 桌宠的眨眼状态机在"闭眼"时取同一下标的闭眼帧。动画本身已经画了眨眼（如待机）时，{@code blinkFrames} 为空。
 *
 * @param frames      睁眼帧，至少一帧
 * @param blinkFrames 闭眼帧：为空，或与 {@code frames} 等长
 * @param loop        是否循环播放；不循环的动作播完后回到待机
 */
public record Animation(List<Frame> frames, List<Frame> blinkFrames, boolean loop) {

    /**
     * 校验参数，并把两个列表复制为不可变列表。
     *
     * @throws NullPointerException     列表或其中的元素为 {@code null}
     * @throws IllegalArgumentException {@code frames} 为空，或 {@code blinkFrames} 非空却与 {@code frames} 不等长
     */
    public Animation {
        frames = List.copyOf(frames);
        blinkFrames = List.copyOf(blinkFrames);
        if (frames.isEmpty()) {
            throw new IllegalArgumentException("动画至少要有一帧");
        }
        if (!blinkFrames.isEmpty() && blinkFrames.size() != frames.size()) {
            throw new IllegalArgumentException(
                    "闭眼帧数 " + blinkFrames.size() + " 与睁眼帧数 " + frames.size() + " 不一致");
        }
    }

    /** 是否带闭眼帧。 */
    public boolean hasBlinkFrames() {
        return !blinkFrames.isEmpty();
    }
}
