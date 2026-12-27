package cn.edu.buaa.soft.polypet.plugin.tray;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.app.AppService;
import cn.edu.buaa.soft.polypet.api.service.tray.TrayMenu;

import java.util.Objects;

/**
 * 托盘插件：在系统托盘放一个图标，提供 {@code tray} 服务（托盘菜单插槽），自己只添加"退出"。
 *
 * <p>其他功能的入口由各插件往插槽里添加，例如 {@code pet-tray} 添加"显示/隐藏桌宠"、插件中心添加"插件中心"。
 * 托盘只依赖 {@code app}，不依赖桌宠，所以桌宠重启时托盘和挂在托盘上的插件都不受影响。
 * 当前系统没有托盘时 {@code apply} 失败，本条目进入"故障"并说明原因。
 */
public final class TrayPlugin implements Plugin<Void> {

    /** 把托盘图标装进系统托盘，返回移除它的撤销函数。测试时换成不碰系统托盘的实现。 */
    @FunctionalInterface
    interface IconInstaller {

        /**
         * @param onMenuRequest 用户点击图标时调用
         * @throws Exception 装不上图标；消息应说明原因
         */
        Disposable install(TrayIconHost.MenuRequest onMenuRequest) throws Exception;
    }

    private final IconInstaller installer;

    /** 内核通过它创建插件：图标装进真正的系统托盘。 */
    public TrayPlugin() {
        this(TrayIconHost::install);
    }

    TrayPlugin(IconInstaller installer) {
        this.installer = Objects.requireNonNull(installer, "图标安装方式");
    }

    @Override
    public void apply(Context ctx, Void config) throws Exception {
        AppService app = ctx.get(AppService.KEY);
        OrderedSlot<MenuItem> menu = new OrderedSlot<>(ctx, MenuItem::order, () -> { });
        TrayPopup popup = new TrayPopup(menu, ctx.logger(), ctx::ui);
        // 菜单的锚点窗口在第一次弹出时才创建，这里只登记卸载时关闭它。
        ctx.effect(() -> () -> ctx.ui(popup::close));
        Disposable icon = installer.install((x, y) -> ctx.ui(() -> popup.show(x, y)));
        ctx.effect(() -> icon);
        TrayMenu tray = () -> menu;
        ctx.provide(TrayMenu.KEY, tray);
        menu.add(new MenuItem("退出", MenuItem.ORDER_LAST, () -> ctx.ui(app::exit)));
    }
}
