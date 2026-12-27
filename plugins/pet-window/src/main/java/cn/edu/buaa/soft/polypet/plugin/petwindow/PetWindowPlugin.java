package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.input.InputSource;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;

/**
 * 桌宠窗口插件：用注入的角色包画出桌宠，提供 {@code pet} 服务。
 *
 * <p>这个类只负责组装，每一项注册都经过 ctx，卸载时内核按逆序撤销：先停止跟随输入、撤下菜单项，
 * 再让 {@code pet} 服务下线（依赖它的插件随之停下），最后关闭窗口。
 * {@code input} 是可选依赖：有输入源时桌宠随敲击做动作，没有时只待机；输入源出现或消失时内核会重启本条目，
 * 窗口关掉再打开，靠位置记忆回到原处。
 */
public final class PetWindowPlugin implements Plugin<PetWindowConfig> {

    /** "隐藏桌宠"排在其他插件的菜单项之后、"退出"类菜单项之前。 */
    static final int HIDE_ORDER = MenuItem.ORDER_LAST - 100;

    @Override
    public void apply(Context ctx, PetWindowConfig config) {
        double scale = (config == null ? new PetWindowConfig(null) : config).scale();
        CharacterPack character = ctx.get(CharacterPack.KEY);
        PetController pet = new PetController(ctx, character, scale,
                new PlacementStore(ctx::dataDir, ctx.logger()), System::nanoTime);
        ctx.effect(() -> {
            ctx.ui(pet::open);
            return () -> ctx.ui(pet::close);
        });
        ctx.provide(Pet.KEY, new PetService(ctx, character, pet));
        // 插槽句柄已由本条目的 effect 管理，卸载时自动撤销，不需要再 track。
        pet.menu().add(new MenuItem("隐藏桌宠", HIDE_ORDER, () -> ctx.ui(pet::hide)));
        if (ctx.find(InputSource.KEY).isPresent()) {
            followInput(ctx, pet);
        }
    }

    /** 按下时换一只鳍，全部松开时抬鳍；右键菜单打开期间吞掉敲击，避免选菜单时桌宠乱动、计数增加。 */
    private static void followInput(Context ctx, PetController pet) {
        ctx.on(InputSource.TAP, signal -> ctx.ui(pet::tap));
        ctx.on(InputSource.RELEASE, signal -> {
            boolean allUp = signal.held() == 0;
            ctx.ui(() -> pet.release(allUp));
        });
        ctx.on(InputSource.FILTER, (signal, next) -> pet.menuOpen() ? Boolean.FALSE : next.get());
    }
}
