package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import java.time.Duration;
import java.util.List;

/** 详情只留在暂存面板。件数可恢复，含路径的详细错误不进入短通知。 */
final class StagingFeedback {
    record Frame(int count, Runnable open) {}
    record Message(String owner, Notice notice) {}
    static final OverlayChannel<Frame> COUNTS = OverlayChannel.of("staging-overlay", Frame.class);
    static final EventKey<Message> MESSAGE = EventKey.of("staging-overlay/message", Message.class);

    private String detail = "";
    private int count;
    private Context context;
    private Runnable publish;
    private Runnable open;

    void attach(Context ctx, Runnable openPanel) {
        context = ctx;
        open = () -> ctx.ui(openPanel);
        publish = COUNTS.publish(ctx, () -> new Frame(count, open));
    }

    String detail() {
        return detail;
    }

    void count(int value) {
        if (value == count) return;
        count = value;
        if (publish != null) publish.run();
    }

    void show(String detail, String shortMessage, Notice.Level level) {
        this.detail = detail;
        if (shortMessage == null || context == null) return;
        String owner = context.entryId();
        var notice = new Notice(shortMessage, "", level, List.of(new Notice.Action("打开暂存区", open)),
                Duration.ofSeconds(4), owner);
        context.emit(MESSAGE, new Message(owner, notice));
    }
}
