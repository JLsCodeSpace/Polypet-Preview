package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;

/** 窗口便签入口。每次启用独立组装会话，仅使用桌宠公开的插槽。 */
public final class WindowNotesPlugin implements Plugin<Void> {
    /** 先取得必需服务再申请资源，任一注册失败时由内核逆序撤销。 */
    @Override
    public void apply(Context ctx, Void config) {
        Pet pet = ctx.get(Pet.KEY);
        var session = new NotesSession(ctx);
        ctx.effect(() -> session::stop);
        ctx.track(pet.menu().add(new MenuItem("给当前窗口留言", 50, () -> ctx.ui(session::compose))));
        ctx.track(pet.menu().add(new MenuItem("管理窗口便签", 51, () -> ctx.ui(session::manage))));
        session.start();
    }
}
