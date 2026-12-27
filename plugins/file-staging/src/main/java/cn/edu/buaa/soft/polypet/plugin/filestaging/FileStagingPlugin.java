package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;

/** 为桌宠注册资料暂存区入口，停用时归还点击和拖放。 */
public final class FileStagingPlugin implements Plugin<FileStagingConfig> {
    /** 注册拖放、菜单及可选的左键认领，后台任务和面板随本次启动撤销。 */
    @Override
    public void apply(Context ctx, FileStagingConfig config) {
        Pet pet = ctx.get(Pet.KEY);
        StagingSession session = new StagingSession(ctx, pet);
        ctx.effect(() -> {
            session.start();
            return () -> {
                session.stop();
                ctx.ui(session::closePanel);
            };
        });
        ctx.track(pet.registerFileDrop("mouth-open", session::dropFiles));
        ctx.track(pet.menu().add(new MenuItem("暂存区", 40, () -> ctx.ui(session::openPanel))));
        if (config == null || config.openOnClick()) {
            ctx.on(Pet.CLICK, click -> {
                ctx.ui(session::openPanel);
                return Boolean.TRUE;
            });
        }
    }
}
