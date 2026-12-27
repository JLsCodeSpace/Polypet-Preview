package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.overlay.PetOverlay;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;

/** 独立系统条目。只持有展示资源，提供方卸载时统一关闭。 */
public final class PetOverlayPlugin implements Plugin<Void> {
    /** 先取得必需服务，失败时尚未申请任何资源。 */
    @Override public void apply(Context ctx, Void ignored) {
        Pet pet = ctx.get(Pet.KEY);
        var service = new OverlayService(ctx);
        ctx.effect(() -> service::close);
        ctx.ui(() -> service.start(pet));
        ctx.provide(PetOverlay.KEY, service);
    }
}
