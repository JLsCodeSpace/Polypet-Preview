package cn.edu.buaa.soft.polypet.api.service.input;

import java.time.Instant;
import java.util.Objects;

/**
 * 一次按下或松开。只说明来自哪类设备、发生在什么时候、之后还按住几个键，<b>不含键值</b>，也不含按键位置。
 * 左右鳍交替由桌宠自己决定。
 *
 * @param device 来源设备
 * @param time   发生时间
 * @param held   本事件之后仍按住的已放行按键数（键盘与鼠标合计）：按下时至少为 1，为 0 表示全部松开
 */
public record InputSignal(Device device, Instant time, int held) {

    /**
     * 校验参数。
     *
     * @throws NullPointerException     {@code device} 或 {@code time} 为 {@code null}
     * @throws IllegalArgumentException {@code held} 为负
     */
    public InputSignal {
        Objects.requireNonNull(device, "设备不能为 null");
        Objects.requireNonNull(time, "时间不能为 null");
        if (held < 0) {
            throw new IllegalArgumentException("按住数不能为负：" + held);
        }
    }
}
