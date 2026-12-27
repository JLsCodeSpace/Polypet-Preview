package cn.edu.buaa.soft.polypet.plugin.focus;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import java.util.HashMap;
import java.util.UUID;

/** 一轮专注的展示可以随时重建。计时、结算、动作和面板始终归原来的条目。 */
public final class FocusOverlayPlugin implements Plugin<Void> {
    record Frame(OverlayStatus status) {}
    static final OverlayChannel<Frame> CHANNEL = OverlayChannel.of("focus-overlay", Frame.class);

    /** 仅恢复最新状态，不重新开始计时或重播完成动作。 */
    @Override
    public void apply(Context ctx, Void ignored) {
        var scope = ctx.track(ctx.get(PetOverlay.KEY).open(ctx.entryId(), ctx::ui));
        var clocks = new HashMap<UUID, StatusHandle>();
        CHANNEL.listen(ctx, (change, frame) -> {
            var id = change.run();
            if (frame == null || frame.status() == null) {
                var clock = clocks.remove(id);
                if (clock != null) clock.dispose();
            } else {
                var clock = clocks.get(id);
                if (clock == null || clock.state() == OverlayState.DISPOSED) {
                    clocks.put(id, scope.showStatus(id.toString(), frame.status()));
                } else {
                    clock.update(frame.status());
                }
            }
        });
    }
}
