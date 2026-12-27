package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;

/** 卡片和详情页共用的小部件。外观都由样式类决定，这里只负责组装。 */
final class Widgets {

    private Widgets() {
    }

    /** 带样式类的文字。 */
    static Label text(String content, String styleClass) {
        Label label = new Label(content);
        label.getStyleClass().add(styleClass);
        return label;
    }

    /** 标题旁的胶囊标签。 */
    static Label tag(String content, String toneClass) {
        Label label = text(content, "tag");
        label.getStyleClass().add(toneClass);
        label.setMinWidth(Label.USE_PREF_SIZE);
        return label;
    }

    /** 插件包图标：圆角方块里放包名的第一个字。包还没有自己的图标字段，统一用这种占位图形。 */
    static Node packageIcon(String name, double size) {
        String initial = name.isBlank() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1));
        StackPane icon = new StackPane(text(initial, "package-initial"));
        icon.getStyleClass().add("package-icon");
        icon.setMinSize(size, size);
        icon.setMaxSize(size, size);
        return icon;
    }
}
