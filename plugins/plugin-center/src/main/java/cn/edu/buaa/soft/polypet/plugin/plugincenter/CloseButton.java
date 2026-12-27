package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;

/**
 * 内容区右上角的关闭按钮：旋转 45° 的圆角方块加一个叉。
 * 颜色和悬停效果在样式表里。
 */
final class CloseButton {

    private CloseButton() {
    }

    /** 造一个关闭按钮，已对齐到所在 {@link StackPane} 的右上角。 */
    static Node create(Runnable onClose) {
        Rectangle diamond = new Rectangle(-12, -12, 24, 24);
        diamond.setArcWidth(11);
        diamond.setArcHeight(11);
        diamond.setRotate(45);
        diamond.getStyleClass().add("close-diamond");
        Group cross = new Group();
        for (int sign : new int[] {-1, 1}) {
            Line stroke = new Line(-5, -5 * sign, 5, 5 * sign);
            stroke.getStyleClass().add("close-cross");
            cross.getChildren().add(stroke);
        }
        StackPane button = new StackPane(new Group(diamond), cross);
        button.getStyleClass().add("close-button");
        button.setMinSize(36, 36);
        button.setMaxSize(36, 36);
        button.setCursor(Cursor.HAND);
        button.setOnMouseClicked(event -> onClose.run());
        StackPane.setAlignment(button, Pos.TOP_RIGHT);
        StackPane.setMargin(button, new Insets(12, 14, 0, 0));
        return button;
    }
}
