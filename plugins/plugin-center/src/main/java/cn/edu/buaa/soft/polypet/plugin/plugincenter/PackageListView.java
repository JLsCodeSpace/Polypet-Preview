package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import javafx.scene.Node;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** 「插件」或「设置」页：页头（标题、副标题）加一列插件包卡片；这一页没有包时显示一句说明。 */
final class PackageListView {

    private PackageListView() {
    }

    static Node create(Section section, List<PackageSummary> packages, Consumer<PackageSummary> open,
                       BiConsumer<PackageSummary, Boolean> toggle) {
        VBox head = new VBox(4, Widgets.text(section.title(), "page-title"),
                Widgets.text(section.subtitle(), "page-subtitle"));
        VBox list = new VBox(2);
        list.getStyleClass().add("card-list");
        for (PackageSummary summary : packages) {
            list.getChildren().add(PackageCard.create(summary, open, toggle));
        }
        if (packages.isEmpty()) {
            list.getChildren().add(Widgets.text("这一页还没有插件。", "empty-text"));
        }
        VBox page = new VBox(24, head, list);
        page.getStyleClass().add("page");
        return Pages.scrollable(page);
    }
}
