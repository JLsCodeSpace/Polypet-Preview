package cn.edu.buaa.soft.polypet.plugin.activity;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.service.study.ActivityQueryService;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** 后台查询历史。只在界面线程分配和核对请求序号，快速翻页时丢弃旧结果。 */
final class ReportLoader {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Context ctx;
    private final ZoneId zone;
    private final ActivityQueryService activity;
    private final FocusQueryService focus;
    private long revision;

    ReportLoader(Context ctx, ZoneId zone, ActivityQueryService activity, FocusQueryService focus) {
        this.ctx = ctx;
        this.zone = zone;
        this.activity = activity;
        this.focus = focus;
    }

    boolean paused() {
        return activity.paused();
    }

    void load(ActivityReport.Page page, Consumer<Optional<ActivityReport>> display, Runnable failure) {
        long request = ++revision;
        worker.execute(() -> {
            try {
                var result = ActivityReport.query(page, zone, activity, focus);
                ctx.ui(() -> { if (revision == request) display.accept(result); });
            } catch (RuntimeException e) {
                ctx.logger().error("日报读取失败", e);
                ctx.ui(() -> { if (revision == request) failure.run(); });
            }
        });
    }

    void stop() {
        worker.shutdownNow();
    }
}
