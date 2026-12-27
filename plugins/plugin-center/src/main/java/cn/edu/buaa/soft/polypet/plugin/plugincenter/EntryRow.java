package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

import java.util.Locale;
import java.util.function.BiConsumer;

/** 详情页「包含的组件」里的一行：一个条目的 id、插件与说明、状态点和状态文字、开关；故障时下方显示原因。 */
final class EntryRow {

    private EntryRow() {
    }

    /** @param unmet 停用的条目现在还不能开启的原因，能开启时为 {@code null} */
    static Node create(EntryInfo entry, String unmet, BiConsumer<EntryInfo, Boolean> toggle) {
        String detail = entry.description().isBlank() ? entry.pluginId() : entry.pluginId() + " · " + entry.description();
        Label sub = Widgets.text(detail, "row-detail");
        VBox text = new VBox(2, Widgets.text(entry.id(), "row-title"), sub);
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);

        Circle dot = new Circle(3.5);
        dot.getStyleClass().addAll("state-dot", "state-" + stateName(entry));
        HBox state = new HBox(6, dot, Widgets.text(stateText(entry), "row-state"));
        state.setAlignment(Pos.CENTER_LEFT);
        state.setMinWidth(HBox.USE_PREF_SIZE);

        String locked = entry.essential() ? "必需组件，不能停用" : unmet;
        Node toggleSwitch = new ToggleSwitch(PackageSummary.isOn(entry), locked,
                on -> toggle.accept(entry, on)).node();
        HBox line = new HBox(14, text, state, toggleSwitch);
        line.setAlignment(Pos.CENTER_LEFT);

        VBox row = new VBox(4, line);
        if (!entry.failureReason().isBlank()) {
            Label reason = Widgets.text("原因：" + entry.failureReason(), "row-failure");
            reason.setWrapText(true);
            row.getChildren().add(reason);
        }
        row.getStyleClass().add("entry-row");
        return row;
    }

    private static String stateText(EntryInfo entry) {
        return switch (entry.status()) {
            case ACTIVE -> "运行中";
            case PENDING -> "等待 " + String.join("、", entry.missingServices());
            case FAILED -> "异常";
            case DISABLED -> "已停用";
        };
    }

    /** 状态点的样式类后缀，颜色在样式表里。 */
    private static String stateName(EntryInfo entry) {
        return entry.status().name().toLowerCase(Locale.ROOT);
    }
}
