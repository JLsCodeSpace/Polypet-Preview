package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;

import java.util.Optional;

/** 侧栏里的一个导航按钮。默认、悬停、选中三态由样式表的 {@code :hover} 和 {@code :selected} 实现。 */
final class NavButton {

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");

    private final HBox root = new HBox(8);

    /**
     * @param section  对应的页面，提供文字和图标描边
     * @param iconPath 图标的 SVG 路径数据；读不到时只显示文字
     * @param onClick  点击时执行
     */
    NavButton(Section section, Optional<String> iconPath, Runnable onClick) {
        StackPane icon = new StackPane();
        icon.getStyleClass().add("nav-icon");
        icon.setMinSize(24, 24);
        icon.setMaxSize(24, 24);
        iconPath.ifPresent(path -> {
            SVGPath shape = new SVGPath();
            shape.setContent(path);
            shape.setStrokeWidth(section.iconStroke());
            shape.getStyleClass().add("nav-icon-shape");
            icon.getChildren().add(shape);
        });
        Label text = new Label(section.title());
        text.getStyleClass().add("nav-text");
        root.getChildren().addAll(icon, text);
        root.getStyleClass().add("nav-button");
        root.setAlignment(Pos.CENTER_LEFT);
        root.setCursor(Cursor.HAND);
        root.setOnMouseClicked(event -> onClick.run());
    }

    Node node() {
        return root;
    }

    void setSelected(boolean selected) {
        root.pseudoClassStateChanged(SELECTED, selected);
    }
}
