package cn.edu.buaa.soft.polypet.plugin.inputdemo;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.input.*;
import java.time.*;

/** 测试工具，不随软件提供：按固定节奏产生可过滤的匿名输入，代替 Windows 输入源。 */
public final class DemoInput implements Plugin<Void>, InputSource {

    private static final Duration PERIOD = Duration.ofMillis(800);

    /** 每次按住的时长。精灵图角色只在按住期间显示拍下的画面，按下后立刻松开就看不到。 */
    private static final Duration HOLD = Duration.ofMillis(100);

    @Override
    public void apply(Context ctx, Void config) {
        ctx.provide(KEY, this);
        ctx.setInterval(PERIOD, () -> {
            var signal = new InputSignal(Device.KEYBOARD, Instant.now(), 1);
            if (ctx.waterfall(FILTER, signal, () -> true)) {
                ctx.emit(TAP, signal);
                ctx.setTimeout(HOLD, () -> ctx.emit(RELEASE, new InputSignal(Device.KEYBOARD, Instant.now(), 0)));
            }
        });
    }
}
