package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import java.util.*;
import java.util.function.Supplier;

/** 仅在浮层服务存在时启用。视图与图片回调随展示条目撤销，前台监测和编辑器继续工作。 */
public final class NotesOverlayPlugin implements Plugin<Void> {
    record Frame(List<Note> pages, Supplier<NoteCard> create, String warning) {}
    static final OverlayChannel<Frame> CHANNEL=OverlayChannel.of("notes-overlay",Frame.class);
    private final Map<UUID,NoteCard> cards=new HashMap<>();

    /** 从当前仍匹配的便签恢复视图。 */
    @Override public void apply(Context ctx, Void ignored) {
        var scope=ctx.track(ctx.get(PetOverlay.KEY).open(ctx.entryId(),ctx::ui));
        ctx.effect(()->()->ctx.ui(()->{
            cards.values().forEach(NoteCard::close);
            cards.clear();
        }));
        CHANNEL.listen(ctx,(change,frame)->{
            if (frame==null || frame.pages().isEmpty()) {
                var card=cards.remove(change.run());
                if (card!=null) card.close();
                return;
            }
            var card=cards.computeIfAbsent(change.run(),id->{
                var created=frame.create().get();
                created.attach(scope,id.toString());
                return created;
            });
            card.render(frame.pages());
            card.warning(frame.warning());
        });
    }
}
