package cn.edu.buaa.soft.polypet.plugin.windownotes;

import javafx.collections.FXCollections;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;

import static cn.edu.buaa.soft.polypet.plugin.windownotes.NoteStyle.*;

/** 显式展示目标。编辑旧便签时保留原规则，刷新列表也不能擅自绑定同名窗口。 */
final class TargetPicker {
    private final NotesSession session;
    private final Note original;
    private final ComboBox<Choice> targets = new ComboBox<>();
    private final ComboBox<Binding.Scope> scope = new ComboBox<>();
    private final ComboBox<Note.Frequency> frequency = new ComboBox<>();
    private final TextField keyword = new TextField();
    private final Label path = label("", "muted");
    private final Label hint = label("", "muted");
    private final Button reload;
    private final VBox box;
    private boolean loading;

    TargetPicker(NotesSession session, Note original) {
        this.session = session;
        this.original = original;
        targets.setId("notes-target");
        targets.setMaxWidth(Double.MAX_VALUE);
        targets.setMinWidth(0);
        HBox.setHgrow(targets, Priority.ALWAYS);
        targets.setPromptText("请选择一个可见窗口");
        targets.setCellFactory(list -> new WindowCell());
        reload = button(session, "刷新窗口", "flat", this::refresh);
        scope.getItems().setAll(Binding.Scope.values());
        scope.setValue(original == null ? Binding.Scope.TITLE : original.binding().scope());
        scope.setId("notes-scope");
        frequency.getItems().setAll(Note.Frequency.values());
        frequency.setValue(original == null ? Note.Frequency.ALWAYS : original.frequency());
        frequency.setId("notes-frequency");
        keyword.setPromptText("例如 QOJ_9922.cpp");
        keyword.setId("notes-keyword");
        if (original != null) {
            keyword.setText(original.binding().keyword());
        }
        HBox.setHgrow(keyword, Priority.ALWAYS);
        path.setMaxWidth(Double.MAX_VALUE);
        hint.setWrapText(true);
        var gap = spacer();
        gap.managedProperty().bind(keyword.managedProperty().not());
        var controls = row(10, scope, keyword, gap, frequency);
        var caption = label("目标窗口", "field-title");
        caption.setMinWidth(Region.USE_PREF_SIZE);
        box = new VBox(7, row(8, caption, targets, reload), path, controls, hint);
        box.getStyleClass().add("target-box");
        scope.setOnAction(event -> explain());
        targets.setOnAction(event -> {
            if (!loading) {
                update(true);
            }
        });
        explain();
        refresh();
    }

    VBox node() {
        return box;
    }

    Note.Frequency frequency() {
        return frequency.getValue();
    }

    Binding binding() {
        Choice selected = targets.getValue();
        if (selected == null || loading) {
            throw new IllegalArgumentException("请选择要绑定的窗口");
        }
        var instance = selected.window() == null ? original.binding().instance() : selected.window().identity();
        var binding = new Binding(scope.getValue(), selected.executable(), keyword.getText(), instance);
        if (binding.expired()) {
            throw new IllegalArgumentException("请选择一个仍在运行的窗口，再保存窗口绑定");
        }
        return binding;
    }

    private void refresh() {
        loading = true;
        reload.setDisable(true);
        var previous = targets.getValue();
        targets.setDisable(true);
        path.setText("正在读取可见窗口…");
        session.choices(result -> {
            var items = new ArrayList<Choice>();
            if (original != null) {
                items.add(new Choice(null, original.binding().executable()));
            }
            for (var window : result.windows()) {
                items.add(new Choice(window, window.executable()));
            }
            targets.setItems(FXCollections.observableArrayList(items));
            targets.setValue(null);
            if (previous != null) {
                if (items.contains(previous)) {
                    targets.setValue(previous);
                }
            } else if (original != null) {
                targets.setValue(items.getFirst());
            } else if (result.selected() != null) {
                targets.setValue(new Choice(result.selected(), result.selected().executable()));
            }
            update(previous == null && original == null && keyword.getText().isBlank());
            if (result.failed()) {
                path.setText("未能列出窗口，请检查权限后刷新");
            }
            loading = false;
            targets.setDisable(false);
            reload.setDisable(false);
        });
    }

    private void update(boolean suggest) {
        Choice selected = targets.getValue();
        if (selected == null) {
            path.setText("未确认最近的窗口，请从列表中选择，或返回目标窗口后刷新");
            targets.setTooltip(null);
            path.setTooltip(null);
            return;
        }
        path.setText(selected.executable());
        path.setTooltip(new Tooltip(selected.executable()));
        targets.setTooltip(new Tooltip(selected.toString()));
        if (suggest) {
            keyword.setText(selected.window() == null ? original.binding().keyword()
                    : Binding.suggest(selected.window().title()));
        }
    }

    private void explain() {
        keyword.setVisible(scope.getValue() == Binding.Scope.TITLE);
        keyword.setManaged(keyword.isVisible());
        hint.setText(switch (scope.getValue()) {
            case TITLE -> "确认标题中稳定的片段。忽略大小写，按字面匹配。标题无法区分所有同名文件或网址。";
            case APP -> "此程序的所有窗口共用便签。切换到其他应用再回来时提醒。";
            case WINDOW -> "只认这一次打开的窗口。关窗、重启或停用插件后，需重新绑定。";
        });
    }

    private record Choice(WindowSnapshot window, String executable) {
        @Override
        public String toString() {
            return window == null ? "保留原绑定  ·  " + WindowSnapshot.appName(executable) : window.display();
        }
    }

    private static final class WindowCell extends ListCell<Choice> {
        @Override
        protected void updateItem(Choice choice, boolean empty) {
            super.updateItem(choice, empty);
            setPrefWidth(452);
            setText(empty || choice == null ? null : choice.toString());
            setTooltip(null);
            if (!empty && choice != null && choice.window() != null) {
                var id = choice.window().identity();
                var info = new Tooltip(choice.window().title() + "\n" + choice.executable()
                        + "\n进程 " + id.pid() + "  ·  窗口 " + Long.toHexString(id.handle()));
                info.setMaxWidth(520);
                info.setWrapText(true);
                setTooltip(info);
            }
        }
    }
}
