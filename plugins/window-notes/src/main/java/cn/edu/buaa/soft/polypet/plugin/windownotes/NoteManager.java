package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.collections.FXCollections;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static cn.edu.buaa.soft.polypet.plugin.windownotes.NoteStyle.*;

/** 主从式管理页。所有操作按稳定 ID 定位，删除使用页内二次确认。 */
final class NoteManager {
    private final NotesSession session;
    private final Stage stage;
    private final ListView<Note> list = new ListView<>();
    private final TextField search = new TextField();
    private final Label count = label("", "muted");
    private final Label message = label("", "warning");
    private final Label title = label("", "detail-title");
    private final Label subtitle = label("", "muted");
    private final VBox details = new VBox(12);
    private final VBox root;
    private final HBox actions = row(8);
    private final NoteBody body;
    private final Button create;
    private final Button retry;
    private List<Note> notes = List.of();
    private boolean updating;
    private Note selected;

    NoteManager(NotesSession session, Runnable onClosed) {
        this.session = session;
        body = new NoteBody(session);
        create = button(session, "＋  新建便签", "accent", session::compose);
        retry = button(session, "重新读取", "flat", session::load);
        var top = WindowHeader.window("管理窗口便签", NOTE_ICON, count, create);
        search.setPromptText("搜索应用、关键词或留言");
        search.textProperty().addListener((value, oldText, newText) -> filter());
        list.setId("notes-list");
        list.setCellFactory(view -> new SummaryCell());
        list.setPlaceholder(label("没有匹配的便签", "muted"));
        list.getSelectionModel().selectedItemProperty().addListener((observable, previous, note) -> {
            if (!updating) {
                select(note);
            }
        });
        VBox.setVgrow(list, Priority.ALWAYS);
        var sidebar = new VBox(10, search, list);
        sidebar.setMinWidth(254);
        sidebar.setPrefWidth(254);
        sidebar.setMaxWidth(254);
        sidebar.getStyleClass().add("notes-sidebar");
        details.setMinWidth(0);
        details.getStyleClass().add("details");
        title.setMaxWidth(Double.MAX_VALUE);
        subtitle.setWrapText(true);
        HBox.setHgrow(details, Priority.ALWAYS);
        VBox.setVgrow(body.node(), Priority.ALWAYS);
        var main = new HBox(14, sidebar, details);
        main.getStyleClass().add("notes-main");
        VBox.setVgrow(main, Priority.ALWAYS);
        message.setWrapText(true);
        message.setMinWidth(0);
        var feedback = row(10, message, spacer(), retry);
        feedback.getStyleClass().add("feedback");
        feedback.visibleProperty().bind(message.textProperty().isNotEmpty());
        feedback.managedProperty().bind(feedback.visibleProperty());
        root = new VBox(top, main, feedback);
        decorate(root, session.css(), "manager");
        stage = stage("管理窗口便签", root, 768, 526);
        stage.setOnHidden(event -> {
            body.clear();
            onClosed.run();
        });
    }

    void show() {
        NoteStyle.show(stage);
    }

    void close() {
        stage.close();
    }

    void render(List<Note> snapshot, boolean loaded, boolean loading, boolean writing, String warning) {
        if (root.getStylesheets().isEmpty() && session.css() != null) {
            root.getStylesheets().add(session.css());
        }
        notes = snapshot;
        retry.setVisible(!loaded && !loading);
        retry.setManaged(retry.isVisible());
        create.setDisable(!loaded || writing);
        actions.setDisable(writing);
        count.setText(notes.size() + " 条");
        notice(warning);
        filter();
    }

    void notice(String text) {
        message.setText(text);
    }

    private void filter() {
        UUID keep = selected == null ? null : selected.id();
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        List<Note> visible = notes.stream().filter(note ->
                (note.binding().summary() + "\n" + note.text()).toLowerCase(Locale.ROOT).contains(query)).toList();
        updating = true;
        list.setItems(FXCollections.observableArrayList(visible));
        if (!visible.isEmpty()) {
            list.getSelectionModel().select(visible.stream().filter(n -> n.id().equals(keep))
                    .findFirst().orElse(visible.getFirst()));
        }
        updating = false;
        select(list.getSelectionModel().getSelectedItem());
    }

    private void select(Note note) {
        Note previous = selected;
        selected = note;
        if (note == null) {
            body.clear();
            var empty = label(notes.isEmpty() ? "还没有窗口便签" : "没有找到便签", "detail-title");
            var hint = label(notes.isEmpty() ? "打开一个文件，右键桌宠，选择「给当前窗口留言」。" : "试试更短的搜索词。", "muted");
            hint.setWrapText(true);
            details.getChildren().setAll(spacer(), icon(), empty, hint, spacer());
            details.setAlignment(javafx.geometry.Pos.CENTER);
            return;
        }
        if (note.equals(previous)) {
            return;
        }
        details.setAlignment(javafx.geometry.Pos.TOP_LEFT);
        title.setText(note.binding().summary());
        title.setTooltip(new Tooltip(note.binding().executable() + "\n" + note.binding().summary()));
        subtitle.setText(note.binding().expired()
                ? "原窗口已失效。点击「编辑 / 改绑」，重新选择目标。"
                : note.binding().scope() + "   ·   " + note.frequency()
                + (note.status() == Note.Status.ACTIVE ? "" : "   ·   " + note.stateLabel()));
        body.show(note, () -> { });
        details.getChildren().setAll(title, subtitle, body.node(), actions);
        normalActions(note);
    }

    private void normalActions(Note note) {
        String toggle = switch (note.status()) {
            case ACTIVE -> "暂停";
            case PAUSED -> "恢复";
            case COMPLETED -> "再次提醒";
        };
        var change = button(session, toggle, "flat", () -> session.toggle(note));
        change.setDisable(note.binding().expired());
        actions.getChildren().setAll(button(session, "编辑 / 改绑", "accent", () -> session.edit(note)), change,
                spacer(), button(session, "删除", "danger", () -> confirm(note)));
    }

    private void confirm(Note note) {
        if (note.equals(selected)) {
            actions.getChildren().setAll(label("删除这条便签及其截图？", "warning"), spacer(),
                    button(session, "取消", "flat", () -> normalActions(note)),
                    button(session, "确认删除", "danger", () -> session.remove(note)));
        }
    }

    private static final class SummaryCell extends ListCell<Note> {
        @Override
        protected void updateItem(Note note, boolean empty) {
            super.updateItem(note, empty);
            setGraphic(null);
            if (!empty && note != null) {
                var name = label(note.binding().summary(), "row-title");
                name.setMinWidth(0);
                HBox.setHgrow(name, Priority.ALWAYS);
                var state = label(note.stateLabel(), "badge");
                state.setMinWidth(Region.USE_PREF_SIZE);
                var summary = label(note.text().isBlank() ? "图片便签" : note.text().strip().lines().findFirst().orElse(""), "muted");
                summary.setMinWidth(0);
                var cell = new VBox(6, row(5, name, spacer(), state), summary);
                cell.setPrefWidth(200);
                cell.setMaxWidth(200);
                setGraphic(cell);
            }
        }
    }
}
