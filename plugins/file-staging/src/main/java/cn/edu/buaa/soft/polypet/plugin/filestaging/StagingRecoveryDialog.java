package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/** 确认删除暂存文件，或从已删除和移走的条目中选择要恢复的文件。 */
final class StagingRecoveryDialog extends Dialog<UUID> {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    static final ButtonType DELETE = new ButtonType("删除暂存文件", ButtonBar.ButtonData.OK_DONE);
    private static final ButtonType CANCEL = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);

    StagingRecoveryDialog(Stage owner, List<StagedEntry> entries) {
        initOwner(owner);
        setTitle("Polypet · 恢复暂存文件");
        WindowFrame.install(this, "恢复暂存文件", "M2 3 V9 H8 M2 9 A10 10 0 1 1 3 17 M12 7 V12 L16 14");
        ListView<StagedEntry> list = new ListView<>();
        list.setAccessibleText("可恢复的文件和原加入时间");
        list.getStyleClass().add("recovery-list");
        list.getItems().setAll(entries.reversed());
        list.setFixedCellSize(40);
        list.setPrefHeight(4 + Math.min(6, entries.size()) * list.getFixedCellSize());
        list.setCellFactory(ignored -> new ListCell<>() {
            private final Label name = new Label();
            private final Label time = new Label();
            private final HBox row = new HBox(12, name, time);

            {
                setPrefWidth(0);
                name.setMinWidth(0);
                name.setMaxWidth(Double.MAX_VALUE);
                name.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
                name.setTooltip(new Tooltip());
                HBox.setHgrow(name, Priority.ALWAYS);
                time.setMinWidth(Region.USE_PREF_SIZE);
                time.getStyleClass().add("file-time");
                row.setAlignment(Pos.CENTER_LEFT);
            }

            @Override
            protected void updateItem(StagedEntry entry, boolean empty) {
                super.updateItem(entry, empty);
                if (empty || entry == null) {
                    setGraphic(null);
                    setAccessibleText(null);
                    return;
                }
                name.setText(entry.name());
                name.getTooltip().setText(entry.name());
                time.setText(TIME.format(Instant.ofEpochMilli(entry.addedAt())));
                setAccessibleText(entry.name() + "，加入于 " + time.getText());
                setGraphic(row);
            }
        });
        var pane = getDialogPane();
        pane.setPrefWidth(460);
        Label title = new Label("选择要放回暂存区的文件");
        title.getStyleClass().add("section-title");
        Label hint = new Label("右侧为加入时间。恢复只会把文件放回清单，不会写回原路径。");
        hint.getStyleClass().add("dialog-hint");
        hint.setWrapText(true);
        pane.setContent(new VBox(10, title, list, hint));
        ButtonType restore = new ButtonType("恢复所选", ButtonBar.ButtonData.OK_DONE);
        pane.getButtonTypes().setAll(restore, CANCEL);
        pane.lookupButton(restore).getStyleClass().add("primary-action");
        pane.lookupButton(restore).disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
        setResultConverter(button -> button == restore ? list.getSelectionModel().getSelectedItem().id() : null);
    }

    static Dialog<ButtonType> confirmDelete(Stage owner, String name) {
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(owner);
        dialog.setTitle("Polypet · 删除暂存文件");
        WindowFrame.install(dialog, "删除暂存文件", "M3 6 H21 M9 6 V3 H15 V6 M5 6 L7 21 H17 L19 6 M10 10 V17 M14 10 V17");
        var pane = dialog.getDialogPane();
        pane.setPrefWidth(396);
        Label title = new Label("删除这份暂存文件？");
        title.getStyleClass().add("section-title");
        Label file = new Label(name);
        file.setWrapText(true);
        Label hint = new Label("之后可以从「恢复」放回清单，文件仍占用磁盘空间。");
        hint.getStyleClass().add("dialog-hint");
        hint.setWrapText(true);
        pane.setContent(new VBox(10, title, file, hint));
        pane.getButtonTypes().setAll(DELETE, CANCEL);
        Button delete = (Button) pane.lookupButton(DELETE);
        delete.getStyleClass().add("delete-action");
        delete.setDefaultButton(false);
        Button cancel = (Button) pane.lookupButton(CANCEL);
        cancel.setDefaultButton(true);
        dialog.setOnShown(event -> cancel.requestFocus());
        return dialog;
    }
}
