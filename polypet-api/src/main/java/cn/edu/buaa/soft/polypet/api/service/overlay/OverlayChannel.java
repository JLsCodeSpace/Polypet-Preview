package cn.edu.buaa.soft.polypet.api.service.overlay;

import cn.edu.buaa.soft.polypet.api.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.*;

/**
 * 同包业务条目与展示条目的快照协议。广播只带身份，展示方在自己的 UI 队列按版本读取。
 * 泛型载荷可使用同一 JAR 内的视图类型，跨包时须使用共享 API 类型。
 */
public record OverlayChannel<T>(EventKey<Change> changed, EventKey<Boolean> sync, BailKey<Change,T> read) {
    /** 每次 apply 使用新的 run，旧实例的撤回不能影响重启后的请求。 */
    public record Change(String owner, UUID run, long revision, boolean withdrawn) {}

    /** 生成同一能力下的变化、同步和查询键。 */
    public static <T> OverlayChannel<T> of(String name, Class<T> type) {
        return new OverlayChannel<>(EventKey.of(name+"/changed",Change.class),
                EventKey.of(name+"/sync",Boolean.class),BailKey.of(name+"/read",Change.class,type));
    }

    /** 业务条目登记快照读取和撤回，返回的通知函数在快照变化时调用。 */
    public Runnable publish(Context ctx, Supplier<T> snapshot) {
        String id=ctx.entryId();
        UUID run=UUID.randomUUID();
        AtomicLong version=new AtomicLong();
        Runnable update=()->ctx.emit(changed,new Change(id,run,version.incrementAndGet(),false));
        ctx.on(read,c -> run.equals(c.run) && c.revision==version.get() ? snapshot.get() : null);
        ctx.on(sync,ignored->ctx.ui(update));
        ctx.effect(()->()->ctx.emit(changed,new Change(id,run,version.incrementAndGet(),true)));
        ctx.ui(update);
        return update;
    }

    /** 展示条目先订阅再请求同步。撤回时向接收者传入空快照，过期回复直接丢弃。 */
    public void listen(Context ctx, BiConsumer<Change,T> receive) {
        ctx.on(changed,c->ctx.ui(()->{
            T frame=c.withdrawn ? null : ctx.bail(read,c);
            if (frame!=null || c.withdrawn) receive.accept(c,frame);
        }));
        ctx.ui(()->ctx.emit(sync,true));
    }
}
