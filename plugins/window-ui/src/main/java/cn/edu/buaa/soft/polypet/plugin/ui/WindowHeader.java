package cn.edu.buaa.soft.polypet.plugin.ui;

import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;

/** 各独立窗口共用的标题栏。插件提供图标和操作，窗口按钮只操作所在的舞台。 */
public final class WindowHeader {
    /** 设置窗口共用的双滑杆轮廓。 */
    public static final String SETTINGS_ICON = "M2 6 H6 M12 6 H22 M2 18 H12 M18 18 H22 "
            + "M6 6 A3 3 0 1 0 12 6 A3 3 0 1 0 6 6 M12 18 A3 3 0 1 0 18 18 A3 3 0 1 0 12 18";

    private WindowHeader() {}

    /** 可最小化的独立窗口。关闭时发送常规关闭请求，保留窗口原有的拦截逻辑。 */
    public static HBox window(String title, String icon, Node... actions) {
        var label = new Label(title);
        label.setMinWidth(Region.USE_PREF_SIZE);
        return create(label, icon, true, actions);
    }

    /** 动态标题随业务刷新，文本过长时为右侧操作保留空间。 */
    public static HBox window(Label title, String icon, Node... actions) {
        title.setMinWidth(0);
        return create(title, icon, true, actions);
    }

    /** 短表单或模态对话框只显示关闭按钮。 */
    public static HBox form(String title, String icon) {
        return create(new Label(title), icon, false);
    }

    private static HBox create(Label heading, String icon, boolean minimizable, Node... actions) {
        var glyph = new SVGPath();
        glyph.setContent(icon);
        glyph.getStyleClass().add("window-glyph");
        var tile = new StackPane(glyph);
        tile.getStyleClass().add("window-tile");
        heading.getStyleClass().add("window-title");
        var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        var bar = new HBox(12, tile, heading, space);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("window-header");
        // 节点光标优先于场景光标。窗口边缘的缩放光标设在场景上，标题栏须跟随它，其余位置显示移动光标。
        bar.cursorProperty().bind(bar.sceneProperty().flatMap(Scene::cursorProperty).orElse(Cursor.MOVE));
        if (actions.length > 0) {
            var tools = new HBox(12, actions);
            tools.setAlignment(Pos.CENTER_RIGHT);
            tools.getStyleClass().add("window-actions");
            bar.getChildren().add(tools);
        }
        bar.getChildren().add(WindowButtons.create(minimizable));
        WindowFrame.draggable(bar);
        return bar;
    }
}
