package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import cn.edu.buaa.soft.polypet.api.service.watcher.WatcherFeed;
import java.util.concurrent.atomic.AtomicBoolean;

/** 独立的展示订阅。卸载只停止界面，不接触端口、文件采样和业务历史。 */
public final class WatcherOverlayPlugin implements Plugin<Void> {
    /** 只合并普通进度刷新，所有业务事件分别交付。 */
    @Override public void apply(Context ctx, Void ignored) {
        var feed=ctx.get(WatcherFeed.KEY);
        var scope=ctx.track(ctx.get(PetOverlay.KEY).open(ctx.entryId(),ctx::ui));
        var pending=new AtomicBoolean();
        ctx.ui(()->{
            var view=new WatchPresentation(feed,scope,ctx::ui);
            ctx.effect(()->()->ctx.ui(view::close));
            ctx.track(feed.subscribe(change->{
                if (change.kind()==WatcherFeed.Kind.UPDATE) {
                    if (pending.compareAndSet(false,true)) ctx.ui(()->{
                        pending.set(false);
                        view.accept(change);
                    });
                } else ctx.ui(()->view.accept(change));
            }));
            if (feed.snapshot().requested()) view.open();
        });
    }
}
