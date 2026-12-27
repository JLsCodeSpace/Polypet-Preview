package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import java.util.HashMap;
import java.util.UUID;

/** 件数与短通知分别占位。短通知结束后件数仍是最新值，重建不重放旧消息。 */
public final class StagingOverlayPlugin implements Plugin<Void> {
    private static final class View {
        private final UUID run;
        private StatusHandle count;
        private OverlayHandle message;

        View(UUID run) { this.run = run; }

        void close() {
            if (count != null) count.dispose();
            if (message != null) message.dispose();
        }
    }

    /** 监听当前业务实例，撤回时同时取消仍在排队的提示。 */
    @Override
    public void apply(Context ctx, Void ignored) {
        var scope = ctx.track(ctx.get(PetOverlay.KEY).open(ctx.entryId(), ctx::ui));
        var views = new HashMap<String, View>();
        StagingFeedback.COUNTS.listen(ctx, (change, frame) -> {
            var view = views.get(change.owner());
            if (frame == null) {
                if (view != null && view.run.equals(change.run())) views.remove(change.owner()).close();
                return;
            }
            if (view == null || !view.run.equals(change.run())) {
                if (view != null) view.close();
                view = new View(change.run());
                views.put(change.owner(), view);
            }
            if (frame.count() == 0) {
                if (view.count != null) view.count.hide();
                return;
            }
            var status = new OverlayStatus("暂存 " + frame.count() + " 份", -1, frame.open());
            if (view.count == null || view.count.state() == OverlayState.DISPOSED) {
                view.count = scope.showStatus("count-" + view.run, status);
            } else {
                view.count.update(status);
                view.count.show();
            }
        });
        ctx.on(StagingFeedback.MESSAGE, event -> ctx.ui(() -> {
            var view = views.get(event.owner());
            if (view != null) view.message = scope.showNotice("message-" + view.run, event.notice());
        }));
    }
}
