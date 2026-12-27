package cn.edu.buaa.soft.polypet.plugin.inputwindows;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.service.input.Device;
import java.time.Instant;

/** 以合成的按下和松开替代原生钩子，复用 Windows 输入源的启动、队列与撤销。 */
public final class SyntheticWindowsInput {
    private InputDispatcher input;

    /** 在当前内核上下文启动一个独立输入源。 */
    public void start(Context ctx) {
        new WindowsInput().start(ctx, dispatcher -> {
            input = dispatcher;
            return () -> {};
        });
    }

    /** 提交一次匿名敲击，时间用于区分测试中的事件。 */
    public void stroke(Instant time) {
        input.offer(new InputDispatcher.Edge(0, Device.KEYBOARD, true, time));
        input.offer(new InputDispatcher.Edge(0, Device.KEYBOARD, false, time));
    }
}
