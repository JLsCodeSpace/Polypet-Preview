package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.Region;

/** 页面共用的外壳。 */
final class Pages {

    private Pages() {
    }

    /** 包进只能竖向滚动的透明滚动面板，内容宽度跟随窗口。 */
    static Node scrollable(Region page) {
        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("page-scroll");
        return scroll;
    }
}
