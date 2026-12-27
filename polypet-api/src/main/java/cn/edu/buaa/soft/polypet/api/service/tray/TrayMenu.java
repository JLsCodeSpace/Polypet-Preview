package cn.edu.buaa.soft.polypet.api.service.tray;

import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.Slot;

/**
 * 系统托盘菜单（服务名 {@code tray}），由 {@code tray} 插件提供。
 *
 * <p>托盘只注入 {@code app}，自己只添加"退出"。其他入口由各插件通过 {@link #menu()} 添加：
 * {@code pet-window} 包里的 {@code pet-tray} 添加"显示/隐藏桌宠"，插件中心添加"插件中心"。
 * 托盘与桌宠互不依赖，桌宠重启时托盘和挂在托盘上的插件不受影响。可在任何线程调用。
 */
public interface TrayMenu {

    /** 服务键。 */
    ServiceKey<TrayMenu> KEY = ServiceKey.of("tray", TrayMenu.class);

    /** 托盘菜单插槽。菜单项的回调在 JavaFX 线程上执行。返回的插槽在本服务存续期间不变。 */
    Slot<MenuItem> menu();
}
