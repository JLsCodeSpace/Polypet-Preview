package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.tray.TrayMenu;

/**
 * 往托盘菜单里加"显示/隐藏桌宠"。
 *
 * <p>这一项由桌宠这边贡献，而不是由托盘自己添加：托盘因此不依赖桌宠，桌宠重启（例如启停输入源）时
 * 只有这一个小插件跟着重启，托盘和挂在托盘上的插件中心都不受影响。以后有多只桌宠时，每只各带一个本插件。
 */
public final class PetTrayPlugin implements Plugin<Void> {

    /** 排在托盘菜单最前面。 */
    static final int ORDER = MenuItem.ORDER_DEFAULT - 100;

    @Override
    public void apply(Context ctx, Void config) {
        Pet pet = ctx.get(Pet.KEY);
        TrayMenu tray = ctx.get(TrayMenu.KEY);
        ctx.track(tray.menu().add(new MenuItem("显示/隐藏桌宠", ORDER, () -> ctx.ui(() -> toggle(pet)))));
    }

    /** 可见就隐藏，隐藏着就显示。 */
    static void toggle(Pet pet) {
        if (pet.isShown()) {
            pet.hide();
        } else {
            pet.show();
        }
    }
}
