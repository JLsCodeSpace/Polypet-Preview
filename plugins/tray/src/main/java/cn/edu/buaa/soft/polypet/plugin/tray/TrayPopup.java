package cn.edu.buaa.soft.polypet.plugin.tray;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 托盘菜单：在点击托盘图标的位置弹出 JavaFX 菜单，内容来自 {@code tray.menu()} 插槽的当前快照。只在 JavaFX 线程上使用。
 *
 * <p>JavaFX 菜单必须挂在某个窗口上，所以在点击处放一个看不见的 1 × 1 UTILITY 窗口当锚点（UTILITY 窗口没有任务栏按钮）。
 * 锚点拿到焦点，用户点到别处时它失去焦点，菜单随之关闭。菜单项的回调属于贡献者，出错时只记警告，不算托盘自己的故障。
 *
 * <p>菜单关闭后锚点要隐藏，否则这个看不见的窗口会一直占着键盘焦点。但不能在菜单的 {@code onHidden} 里直接隐藏：
 * JavaFX 先发出 {@code onHidden}、再释放菜单自己的原生窗口，此时隐藏所属窗口会让 Windows 连带销毁菜单的原生窗口，
 * JavaFX 随后访问它就抛出"窗口已经关闭"。所以隐藏锚点要排到下一轮界面任务里做。
 */
final class TrayPopup {

    private final OrderedSlot<MenuItem> items;
    private final Logger log;
    private final Consumer<Runnable> later;
    private Stage anchor;
    private ContextMenu menu;

    /**
     * @param items 托盘菜单插槽
     * @param log   记录贡献者回调的错误
     * @param later 把任务排到下一轮界面任务（通常是 {@code ctx::ui}）
     */
    TrayPopup(OrderedSlot<MenuItem> items, Logger log, Consumer<Runnable> later) {
        this.items = Objects.requireNonNull(items, "菜单插槽");
        this.log = Objects.requireNonNull(log, "日志");
        this.later = Objects.requireNonNull(later, "界面任务队列");
    }

    /** 在屏幕坐标处弹出菜单，先关掉已经打开的；没有菜单项时不弹出。 */
    void show(double screenX, double screenY) {
        hide();
        List<MenuItem> current = items.items();
        if (current.isEmpty()) {
            return;
        }
        Stage stage = anchor();
        stage.setX(screenX);
        stage.setY(screenY);
        stage.show();
        stage.toFront();
        stage.requestFocus();
        ContextMenu created = new ContextMenu();
        for (MenuItem item : current) {
            javafx.scene.control.MenuItem entry = new javafx.scene.control.MenuItem(item.label());
            entry.setMnemonicParsing(false);
            entry.setOnAction(event -> run(item));
            created.getItems().add(entry);
        }
        created.setOnHidden(event -> {
            if (menu == created) {
                menu = null;
                later.accept(() -> hideAnchor(stage));
            }
        });
        menu = created;
        // 菜单会自己留在屏幕内，所以在任务栏附近时向上展开。
        created.show(stage, screenX, screenY);
    }

    /** 关闭菜单；没有打开时什么也不做。 */
    void hide() {
        if (menu != null) {
            menu.hide();
        }
    }

    /** 关闭菜单并销毁锚点窗口。 */
    void close() {
        hide();
        if (anchor != null) {
            anchor.hide();
            anchor = null;
        }
    }

    /** 菜单关闭后隐藏锚点；这期间又弹出了新菜单，或锚点已被销毁时什么也不做。 */
    private void hideAnchor(Stage stage) {
        if (menu == null && anchor == stage) {
            stage.hide();
        }
    }

    private Stage anchor() {
        if (anchor == null) {
            Stage stage = new Stage(StageStyle.UTILITY);
            Scene scene = new Scene(new Region(), 1, 1, Color.TRANSPARENT);
            String css = stylesheet();
            if (css != null) {
                scene.getStylesheets().add(css);
            }
            stage.setScene(scene);
            stage.setOpacity(0);
            stage.setAlwaysOnTop(true);
            stage.setWidth(1);
            stage.setHeight(1);
            stage.focusedProperty().addListener((property, was, focused) -> {
                if (!focused) {
                    hide();
                }
            });
            anchor = stage;
        }
        return anchor;
    }

    /**
     * 以 data URI 读入菜单样式表；读不到时返回 {@code null}，菜单用 JavaFX 默认样式。
     *
     * <p>不把 jar 内资源的地址直接交给 JavaFX：JavaFX 会经 JDK 的 jar 缓存打开插件 jar 且一直不关，
     * 类加载器关闭后影子副本仍被占用，退出时删不掉，热重载时也换不掉。
     */
    private String stylesheet() {
        try (InputStream css = TrayPopup.class.getResourceAsStream("tray-menu.css")) {
            if (css == null) {
                log.warn("缺少托盘菜单样式表，使用默认样式");
                return null;
            }
            return "data:text/css;base64," + Base64.getEncoder().encodeToString(css.readAllBytes());
        } catch (IOException failure) {
            log.warn("托盘菜单样式表无法读取，使用默认样式", failure);
            return null;
        }
    }

    private void run(MenuItem item) {
        try {
            item.action().run();
        } catch (RuntimeException failure) {
            log.warn("托盘菜单项「" + item.label() + "」的回调出错", failure);
        }
    }
}
