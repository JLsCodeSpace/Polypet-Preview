package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.function.BiConsumer;

/**
 * 插件包详情页，在列表的位置原地打开：返回链接、图标和整体开关、名称与版本、包 id、说明、故障原因，
 * 最后是「包含的组件」，每个条目一行，可以逐个启停。
 */
final class PackageDetailView {

    private PackageDetailView() {
    }

    /**
     * @param section       从哪一页进来，决定返回链接的文字
     * @param summary       要展示的包
     * @param back          点击返回链接
     * @param togglePackage 整体开关收到的目标状态
     * @param toggleEntry   某个条目的开关收到的目标状态
     */
    static Node create(Section section, PackageSummary summary, Runnable back,
                       BiConsumer<PackageSummary, Boolean> togglePackage,
                       BiConsumer<EntryInfo, Boolean> toggleEntry) {
        Label backLink = Widgets.text("‹  " + section.title(), "back-link");
        backLink.setCursor(Cursor.HAND);
        backLink.setOnMouseClicked(event -> back.run());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox head = new HBox(Widgets.packageIcon(summary.name(), 48), spacer);
        head.setAlignment(Pos.CENTER_LEFT);
        if (!summary.entries().isEmpty()) {
            String locked = summary.switchable() ? summary.unmet().orElse(null) : "含必需组件，不能整体停用";
            head.getChildren().add(new ToggleSwitch(summary.switchedOn(), locked,
                    on -> togglePackage.accept(summary, on)).node());
        }

        VBox page = new VBox(backLink, head, titleBlock(summary), components(summary, toggleEntry));
        page.getStyleClass().addAll("page", "detail-page");
        return Pages.scrollable(page);
    }

    private static Node titleBlock(PackageSummary summary) {
        HBox title = new HBox(8, Widgets.text(summary.name(), "detail-title"));
        title.setAlignment(Pos.CENTER_LEFT);
        if (!summary.version().isBlank()) {
            title.getChildren().add(Widgets.tag("v" + summary.version(), "tag-neutral"));
        }
        for (PackageTag tag : summary.tags()) {
            title.getChildren().add(Widgets.tag(tag.label(), tag.styleClass()));
        }
        VBox block = new VBox(8, title);
        if (!summary.id().isBlank()) {
            block.getChildren().add(Widgets.text(summary.id(), "detail-package-id"));
        }
        if (!summary.description().isBlank()) {
            Label description = Widgets.text(summary.description(), "detail-description");
            description.setWrapText(true);
            block.getChildren().add(description);
        }
        block.getStyleClass().add("detail-title-block");
        return block;
    }

    private static Node components(PackageSummary summary, BiConsumer<EntryInfo, Boolean> toggleEntry) {
        HBox heading = new HBox(8, Widgets.text("包含的组件", "section-heading"),
                Widgets.text(summary.componentCounts(), "section-count"));
        heading.setAlignment(Pos.BASELINE_LEFT);
        VBox section = new VBox(heading);
        section.getStyleClass().add("detail-section");
        for (EntryInfo entry : summary.entries()) {
            section.getChildren().add(EntryRow.create(entry, summary.unmet(entry).orElse(null), toggleEntry));
        }
        if (summary.entries().isEmpty()) {
            section.getChildren().add(Widgets.text("配置里还没有使用这个插件包。", "empty-text"));
        }
        return section;
    }
}
