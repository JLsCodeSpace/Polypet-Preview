package cn.edu.buaa.soft.polypet.plugin.activity;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.input.*;
import cn.edu.buaa.soft.polypet.api.service.study.*;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.*;

/** 以事件发生时间判断归属，暂停时仍记入全天。 */
public final class ActivityInput implements Plugin<Void> {
    /** 供内核反射创建，输入监听在挂载时注册。 */
    public ActivityInput() {}

    /** 订阅输入并随卸载断开记录器。缺少专注服务时全部计入普通活动。 */
    @Override
    public void apply(Context ctx, Void config) {
        var activity = ctx.get(ActivityRecorder.KEY);
        var focus = ctx.find(FocusQueryService.KEY).orElse(null);
        ctx.effect(() -> {
            activity.connect(true);
            return () -> activity.connect(false);
        });
        ctx.on(InputSource.TAP, signal -> {
            long at = signal.time().toEpochMilli();
            activity.tap(at, signal.device() == Device.KEYBOARD, owner(focus, at));
        });
    }

    static String owner(FocusQueryService focus, long at) {
        return focus == null ? "" : owner(focus.snapshot(), at);
    }

    static String owner(State state, long at) {
        Round current = state.current();
        if (current != null && contains(current, at, state.phase() == Phase.FOCUSING)) return current.id();
        for (Round r : state.history().reversed()) {
            if (r.end() <= at) break;
            if (contains(r, at, false)) return r.id();
        }
        return "";
    }

    private static boolean contains(Round r, long time, boolean running) {
        for (Segment part : r.segments()) {
            if (part.start() <= time && (time < part.end() || running && part == r.segments().getLast()
                    && (r.plan() == 0 || r.duration() < r.plan()))) return true;
        }
        return false;
    }
}
