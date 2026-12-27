package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import cn.edu.buaa.soft.polypet.api.service.character.Frame;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * 一个动作的时间轴：只记每帧显示多久，用来回答"开始后过了这么久，该显示第几帧"。
 *
 * <p>身体状态机只依赖它，不碰图片，所以可以脱离 JavaFX 测试。时间单位是纳秒。
 */
final class Clip {

    /** 第 i 帧结束的时刻（从动作开始算起），递增。 */
    private final long[] frameEnds;

    /**
     * @param durations 每帧时长，至少一帧，均为正
     * @throws IllegalArgumentException 没有帧或时长不为正
     */
    Clip(List<Duration> durations) {
        if (durations.isEmpty()) {
            throw new IllegalArgumentException("动作至少要有一帧");
        }
        frameEnds = new long[durations.size()];
        long end = 0;
        for (int i = 0; i < frameEnds.length; i++) {
            Duration duration = durations.get(i);
            if (duration.isNegative() || duration.isZero()) {
                throw new IllegalArgumentException("帧时长必须为正");
            }
            end = Math.addExact(end, duration.toNanos());
            frameEnds[i] = end;
        }
    }

    /** 按角色包里的动画建立时间轴。 */
    static Clip of(Animation animation) {
        return new Clip(animation.frames().stream().map(Frame::duration).toList());
    }

    /** 播完一遍的总时长（纳秒）。 */
    long length() {
        return frameEnds[frameEnds.length - 1];
    }

    /**
     * 开始后经过 {@code elapsed} 纳秒时应显示的帧号。超过总时长后从头循环；负数按 0 处理。
     */
    int frameAt(long elapsed) {
        return frameAtOffset(Math.floorMod(Math.max(0, elapsed), length()));
    }

    /** 单次播放：到末帧后继续返回末帧。 */
    int heldFrameAt(long elapsed) {
        return frameAtOffset(Math.clamp(elapsed, 0, length() - 1));
    }

    private int frameAtOffset(long offset) {
        int found = Arrays.binarySearch(frameEnds, offset);
        // 恰好落在某帧的结束时刻，就已经轮到下一帧。
        return found >= 0 ? found + 1 : -found - 1;
    }
}
