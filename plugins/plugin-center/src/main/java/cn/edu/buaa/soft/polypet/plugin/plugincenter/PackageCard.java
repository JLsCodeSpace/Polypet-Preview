package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 列表里的一张插件包卡片：图标、名称和标签、一行说明、右侧开关；故障时下方多一行红字。
 * 整张卡片可点击进入详情，开关自己消费点击，不会误触发进入详情。
 */
final class PackageCard {

    private PackageCard() {
    }

    /**
     * @param summary 卡片数据
     * @param open    点击卡片时进入详情
     * @param toggle  点击开关时收到目标状态
     */
    static Node create(PackageSummary summary, Consumer<PackageSummary> open,
                       BiConsumer<PackageSummary, Boolean> toggle) {
        HBox title = new HBox(8, Widgets.text(summary.name(), "card-title"));
        title.setAlignment(Pos.CENTER_LEFT);
        for (PackageTag tag : summary.tags()) {
            title.getChildren().add(Widgets.tag(tag.label(), tag.styleClass()));
        }
        VBox main = new VBox(4, title);
        if (!summary.description().isBlank()) {
            main.getChildren().add(Widgets.text(summary.description(), "card-description"));
        }
        main.setMinWidth(0);
        main.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(main, Priority.ALWAYS);

        HBox head = new HBox(14, Widgets.packageIcon(summary.name(), 48), main);
        head.setAlignment(Pos.CENTER_LEFT);
        if (!summary.entries().isEmpty()) {
            String locked = summary.switchable() ? summary.unmet().orElse(null)
                    : "含必需组件，不能整体停用；可在详情里逐个启停";
            head.getChildren().add(new ToggleSwitch(summary.switchedOn(), locked,
                    on -> toggle.accept(summary, on)).node());
        }

        VBox card = new VBox(head);
        for (String failure : summary.failures()) {
            Label reason = Widgets.text(failure, "card-failure");
            reason.setWrapText(true);
            card.getChildren().add(reason);
        }
        card.getStyleClass().add("package-card");
        card.setCursor(Cursor.HAND);
        card.setOnMouseClicked(event -> open.accept(summary));
        return card;
    }
}
