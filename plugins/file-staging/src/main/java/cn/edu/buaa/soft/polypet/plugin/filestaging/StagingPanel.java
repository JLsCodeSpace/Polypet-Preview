package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.event.EventHandler;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.List;
import java.util.function.Consumer;

/** JavaFX 面板，只负责显示状态、收集用户选择和打开系统文件对话框。 */
final class StagingPanel {
    private final Context ctx;
    private final StagingSession session;
    private final Stage stage = new Stage();
    private final StagingTable table = new StagingTable();
    private final Label count = label("共 0 份", "item-count");
    private final Label sourceCaption = label("来源", "source-caption");
    private final Label source = new Label();
    private final Button selection = new Button();
    private final HBox sourceLine = new HBox(8, sourceCaption, source, spacer(), selection);
    private final Label message = new Label();
    private final ScrollPane feedback = new ScrollPane(message);
    private final Button paste = new Button("粘贴", StagingIcon.PASTE.draw());
    private final Button take = new Button();
    private final Button locate = new Button("重新定位");
    private final Button remove = new Button("移除");
    private final Button zip = new Button();
    private final Button recovery = new Button("恢复", StagingIcon.RECOVER.draw());
    private final Button settings = new Button("暂存区设置", StagingIcon.SETTINGS.draw());
    private final EventHandler<KeyEvent> shortcuts;
    private final ListChangeListener<StagingRow> selectionChanged = ignored -> updateActions();
    private final ChangeListener<Boolean> focused;
    private final StagingDrag drag;
    private final StagingDialogs dialogs;
    private boolean busy;

    StagingPanel(Context ctx, StagingSession session) {
        this.ctx = ctx;
        this.session = session;
        this.dialogs = new StagingDialogs(stage, session);
        var clipboard = new StagingClipboard(session);
        this.shortcuts = new StagingShortcuts(ctx, table, clipboard);
        paste.setOnAction(event -> ctx.ui(clipboard::paste));
        stage.setTitle("Polypet · 资料暂存区");
        stage.setMinWidth(520);
        stage.setMinHeight(370);
        var content = new VBox(12, fileList(), feedbackBox(), actions());
        content.getStyleClass().add("staging-content");
        VBox.setVgrow(content, Priority.ALWAYS);
        var root = new VBox(header(), content);
        root.getStyleClass().add("staging-panel");
        Scene scene = new Scene(root, 680, 460);
        applyStyles(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, shortcuts);
        WindowFrame.install(stage, scene);
        drag = new StagingDrag(ctx, table, session);
        focused = (ignored, previous, nowFocused) -> {
            if (nowFocused) {
                ctx.ui(session::refresh);
            }
        };
        stage.focusedProperty().addListener(focused);
        updateActions();
    }

    void show() {
        stage.show();
        stage.setIconified(false);
        stage.toFront();
        stage.requestFocus();
    }

    void close() {
        dialogs.close();
        drag.close();
        for (Button button : List.of(paste, settings, recovery, selection, take, locate, remove, zip)) {
            button.setOnAction(null);
        }
        stage.getScene().removeEventFilter(KeyEvent.KEY_PRESSED, shortcuts);
        stage.focusedProperty().removeListener(focused);
        table.getSelectionModel().getSelectedItems().removeListener(selectionChanged);
        stage.close();
    }

    void render(List<StagingRow> rows) {
        table.render(rows);
        count.setText("共 " + rows.size() + " 份");
        updateActions();
    }

    void feedback(String text) {
        message.setText(text);
        feedback.setVvalue(0);
        feedback.setVisible(!text.isBlank());
    }

    void exporting(boolean busy) {
        this.busy = busy;
        updateActions();
    }

    void preferencesChanged() {
        updateActions();
    }

    private HBox header() {
        paste.setTooltip(new Tooltip("粘贴文件或截图 (Ctrl+V)"));
        recovery.setTooltip(new Tooltip("找回已删除或移走的暂存文件"));
        settings.setTooltip(new Tooltip("暂存区设置。主体设置请从系统托盘打开「控制中心」"));
        recovery.setOnAction(event -> ctx.ui(session::openRecovery));
        settings.setOnAction(event -> ctx.ui(dialogs::settings));
        HBox tools = new HBox(2, paste, recovery, settings);
        tools.getStyleClass().add("panel-tools");
        tools.setAlignment(Pos.CENTER_RIGHT);
        HBox header = WindowHeader.window("资料暂存区", StagingIcon.FOLDER.path(), count, tools);
        // 为「移动粘贴」和多位数计数预留空间，窄窗口保留图标和键盘访问。
        var display = Bindings.when(header.widthProperty().lessThan(660))
                .then(ContentDisplay.GRAPHIC_ONLY).otherwise(ContentDisplay.LEFT);
        for (Button button : List.of(paste, recovery, settings)) {
            button.accessibleTextProperty().bind(button.textProperty());
            button.contentDisplayProperty().bind(display);
            button.setMinWidth(Region.USE_PREF_SIZE);
        }
        return header;
    }

    private VBox fileList() {
        table.getSelectionModel().getSelectedItems().addListener(selectionChanged);
        sourceCaption.setMinWidth(Region.USE_PREF_SIZE);
        source.getStyleClass().add("source-path");
        source.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
        source.setMinWidth(0);
        source.setTooltip(new Tooltip());
        selection.getStyleClass().add("selection-action");
        selection.setMinWidth(Region.USE_PREF_SIZE);
        selection.setOnAction(event -> {
            if (table.getSelectionModel().isEmpty()) {
                table.getSelectionModel().selectAll();
            } else {
                table.getSelectionModel().clearSelection();
            }
            table.requestFocus();
        });
        sourceLine.getStyleClass().add("source-line");
        sourceLine.setAlignment(Pos.CENTER_LEFT);
        sourceLine.managedProperty().bind(sourceLine.visibleProperty());
        VBox list = new VBox(table, sourceLine);
        list.getStyleClass().add("file-list");
        list.setMinHeight(0);
        table.setMinHeight(0);
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox.setVgrow(list, Priority.ALWAYS);
        return list;
    }

    private ScrollPane feedbackBox() {
        message.getStyleClass().add("feedback-message");
        message.setWrapText(true);
        message.setMaxWidth(Double.MAX_VALUE);
        feedback.getStyleClass().add("feedback-box");
        feedback.setFitToWidth(true);
        feedback.prefViewportHeightProperty().bind(Bindings.createDoubleBinding(
                () -> Math.min(68, message.prefHeight(Math.max(160, feedback.getWidth() - 18))),
                feedback.widthProperty(), message.textProperty(), message.fontProperty(), message.paddingProperty()));
        feedback.setMinHeight(Region.USE_PREF_SIZE);
        feedback.setMaxHeight(72);
        feedback.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        feedback.managedProperty().bind(feedback.visibleProperty());
        feedback.setVisible(false);
        return feedback;
    }

    private HBox actions() {
        remove.setTooltip(new Tooltip());
        take.setOnAction(event -> {
            List<StagedEntry> selected = entries(table.selection());
            if (!selected.isEmpty()) {
                ctx.ui(() -> {
                    if (!take.isDisabled()) {
                        dialogs.take(selected, take.getText());
                    }
                });
            }
        });
        locate.setOnAction(event -> withSelection(dialogs::locate));
        remove.setOnAction(event -> withSelection(entry -> {
            if (!busy) {
                dialogs.remove(entry);
            }
        }));
        zip.setOnAction(event -> {
            List<StagingRow> selected = table.selection();
            List<StagedEntry> requested = entries(selected.isEmpty() ? table.getItems() : selected);
            if (!requested.isEmpty()) {
                ctx.ui(() -> {
                    if (!zip.isDisabled()) {
                        dialogs.zip(requested, zip.getText());
                    }
                });
            }
        });
        remove.getStyleClass().add("danger-action");
        zip.getStyleClass().add("primary-action");
        HBox actions = new HBox(8, locate, remove, spacer(), take, zip);
        actions.getStyleClass().add("file-actions");
        actions.visibleProperty().bind(sourceLine.visibleProperty());
        actions.managedProperty().bind(actions.visibleProperty());
        actions.setAlignment(Pos.CENTER_LEFT);
        return actions;
    }

    private void updateActions() {
        List<StagingRow> selected = table.selection();
        StagingRow row = selected.size() == 1 ? selected.getFirst() : null;
        boolean moveTake = session.preferences().take() == StagingPreferences.Output.MOVE;
        boolean moveZip = session.preferences().zip() == StagingPreferences.Output.MOVE;
        boolean waitingForSettings = session.settingsPending();
        take.setText(moveTake ? "移动取出" : "取出所选");
        String scope = selected.isEmpty() ? "全部" : "所选";
        zip.setText(moveZip ? "打包" + scope + "并移走" : "导出" + scope + "为 ZIP");
        boolean managed = row != null && row.entry().isManaged();
        remove.setText(managed ? "删除暂存文件" : "移除记录");
        remove.getTooltip().setText(managed ? "删除后可从「恢复」放回清单" : "只移除这条记录，原文件保留在原处");
        take.setDisable(busy || waitingForSettings || selected.isEmpty());
        locate.setDisable(busy || row == null || (managed && row.status() != FileStatus.MISSING));
        remove.setDisable(busy || row == null);
        zip.setDisable(busy || waitingForSettings || table.getItems().isEmpty());
        recovery.setDisable(busy);
        paste.setDisable(waitingForSettings);
        settings.setDisable(waitingForSettings);
        paste.setText(session.preferences().paste() == StagingPreferences.Intake.MOVE ? "移动粘贴" : "粘贴");
        showSource(selected.size(), row);
    }

    private void showSource(int selected, StagingRow row) {
        selection.setText(selected == 0 ? "全选" : "取消选择");
        sourceCaption.setText(row != null ? "来源" : "已选 " + selected + " 份");
        sourceCaption.setVisible(selected > 0);
        sourceCaption.setManaged(selected > 0);
        String location = selected == 0 ? "按住 Ctrl 或 Shift 多选，Ctrl+A 全选" : "可直接拖出，或按 Ctrl+C 复制";
        if (row != null) {
            location = row.entry().isManaged() ? "暂存区内的文件" : row.entry().path();
        }
        source.setText(location);
        source.getTooltip().setText(location);
        sourceLine.setVisible(!table.getItems().isEmpty());
    }

    private void withSelection(Consumer<StagedEntry> action) {
        List<StagingRow> selected = table.selection();
        if (selected.size() == 1) {
            ctx.ui(() -> action.accept(selected.getFirst().entry()));
        }
    }

    void showRecovery(List<StagedEntry> entries) {
        dialogs.recovery(entries);
    }

    private static List<StagedEntry> entries(List<StagingRow> rows) {
        return rows.stream().map(StagingRow::entry).toList();
    }

    private void applyStyles(Scene scene) {
        try (InputStream css = StagingPanel.class.getResourceAsStream("staging-panel.css")) {
            if (css == null) {
                ctx.logger().warn("缺少暂存面板样式，使用默认样式");
                return;
            }
            scene.getStylesheets().add("data:text/css;base64," + Base64.getEncoder().encodeToString(css.readAllBytes()));
        } catch (IOException failure) {
            ctx.logger().warn("暂存面板样式无法读取，使用默认样式", failure);
        }
    }

    private static Label label(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    private static Region spacer() {
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        return spacer;
    }
}
