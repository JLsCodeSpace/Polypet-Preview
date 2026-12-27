package cn.edu.buaa.soft.polypet.plugin.neon;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;

import java.io.IOException;

/**
 * 士小信 Neon：开启后桌宠改用实时绘制，并提供右键「Neon 动作」；停用后恢复原版。
 *
 * <p>插件开关就是外观开关，所以不另存偏好。清单注入士小信专属的服务，换成别的角色时由内核停下本插件，
 * 换回士小信后自动恢复，这里不需要判断当前是哪个角色。
 */
public final class NeonPlugin implements Plugin<Void> {
    /** 素材损坏或动作表与当前士小信不一致时抛出异常，由内核隔离故障，桌宠仍显示原版。 */
    @Override public void apply(Context ctx, Void config) throws IOException {
        var pet = ctx.get(Pet.KEY);
        var original = ctx.get(CharacterPack.keyOf("shi-xiao-xin"));
        ctx.track(pet.changeAppearance(NeonPack.load()));

        var panel = new NeonActions(original.displayName(), gesture -> ctx.ui(() -> {
            if (!pet.isShown()) pet.show();
            pet.play(gesture.id);
        }));
        ctx.effect(() -> () -> ctx.ui(panel::close));
        ctx.track(pet.menu().add(new MenuItem("Neon 动作", 30, () -> ctx.ui(panel::open))));
    }
}
