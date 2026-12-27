package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;

import java.util.List;
import java.util.Objects;

/**
 * 桌宠的右键菜单：每次打开时按 {@code pet.menu()} 插槽的当前内容重新生成，没有菜单项时不弹出。
 *
 * <p>菜单项的回调属于贡献者（见 {@link MenuItem}）：这里捕获它抛出的异常并记一条警告，不算作桌宠自己的故障。
 * 菜单是否打开可以在任何线程查询，输入过滤据此在菜单打开期间吞掉敲击。其余方法只在 JavaFX 线程上调用。
 */
final class PetMenu {

    private final OrderedSlot<MenuItem> items;
    private final Logger log;
    private ContextMenu menu;
    private volatile boolean open;

    PetMenu(OrderedSlot<MenuItem> items, Logger log) {
        this.items = Objects.requireNonNull(items, "菜单插槽");
        this.log = Objects.requireNonNull(log, "日志");
    }

    /** 在屏幕坐标处弹出菜单，先关掉已经打开的。 */
    void show(Node anchor, double screenX, double screenY) {
        close();
        List<MenuItem> current = items.items();
        if (current.isEmpty()) {
            return;
        }
        ContextMenu created = new ContextMenu();
        for (MenuItem item : current) {
            javafx.scene.control.MenuItem entry = new javafx.scene.control.MenuItem(item.label());
            entry.setMnemonicParsing(false);
            entry.setOnAction(event -> run(item));
            created.getItems().add(entry);
        }
        created.setOnShowing(event -> open = true);
        created.setOnHidden(event -> open = false);
        menu = created;
        created.show(anchor, screenX, screenY);
    }

    /** 关闭菜单；没有打开时什么也不做。 */
    void close() {
        if (menu != null) {
            menu.hide();
            menu = null;
        }
        open = false;
    }

    /** 菜单是否正打开着。任何线程都可以调用。 */
    boolean isOpen() {
        return open;
    }

    private void run(MenuItem item) {
        try {
            item.action().run();
        } catch (RuntimeException failure) {
            log.warn("菜单项「" + item.label() + "」的回调出错", failure);
        }
    }
}
