package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;

/** 逐项选择暂存输入和输出的行为。 */
final class StagingSettingsDialog extends Dialog<StagingPreferences> {
    StagingSettingsDialog(Stage owner, StagingPreferences current) {
        initOwner(owner);
        setTitle("Polypet · 暂存区设置");
        WindowFrame.install(this, "暂存区设置", WindowHeader.SETTINGS_ICON);
        var drop = choice(current.drop(), StagingPreferences.Intake.values());
        var paste = choice(current.paste(), StagingPreferences.Intake.values());
        var drag = output(current.drag(), "复制", "移动");
        var take = output(current.take(), "复制", "移动");
        var zip = output(current.zip(), "打包并保留来源", "打包后移走原件");

        GridPane settings = new GridPane();
        settings.setHgap(36);
        settings.setVgap(10);
        section(settings, 0, "加入暂存区");
        add(settings, 1, "拖给桌宠", drop);
        add(settings, 2, "粘贴文件 (Ctrl+V)", paste);
        settings.add(new Separator(), 0, 3, 2, 1);
        section(settings, 4, "取出与导出");
        add(settings, 5, "从清单拖出", drag);
        add(settings, 6, "取出所选", take);
        add(settings, 7, "导出 ZIP", zip);
        Label hint = new Label("移动会移走原件。移动取出和打包后可从「恢复」找回。\n拖出移动由系统处理，无法从暂存区恢复。");
        hint.getStyleClass().add("dialog-hint");
        hint.setWrapText(true);
        var pane = getDialogPane();
        pane.setPrefWidth(404);
        pane.setContent(new VBox(14, settings, hint));
        ButtonType save = new ButtonType("保存", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
        pane.getButtonTypes().setAll(save, cancel);
        pane.lookupButton(save).getStyleClass().add("primary-action");
        setResultConverter(button -> button == save
                ? new StagingPreferences(drop.getValue(), paste.getValue(), drag.getValue(), take.getValue(), zip.getValue())
                : null);
    }

    private static void section(GridPane grid, int row, String text) {
        Label title = new Label(text);
        title.getStyleClass().add("section-title");
        grid.add(title, 0, row, 2, 1);
    }

    private static void add(GridPane grid, int row, String text, ChoiceBox<?> choice) {
        Label label = new Label(text);
        label.setLabelFor(choice);
        grid.addRow(row, label, choice);
        GridPane.setHgrow(choice, Priority.ALWAYS);
    }

    private static ChoiceBox<StagingPreferences.Output> output(StagingPreferences.Output current,
                                                                String copy, String move) {
        var choice = choice(current, StagingPreferences.Output.values());
        choice.setConverter(new StringConverter<>() {
            @Override
            public String toString(StagingPreferences.Output mode) {
                return mode == null ? "" : (mode == StagingPreferences.Output.MOVE ? move : copy);
            }

            @Override
            public StagingPreferences.Output fromString(String text) {
                return move.equals(text) ? StagingPreferences.Output.MOVE : StagingPreferences.Output.COPY;
            }
        });
        return choice;
    }

    private static <T> ChoiceBox<T> choice(T current, T[] modes) {
        ChoiceBox<T> choice = new ChoiceBox<>();
        choice.getItems().setAll(modes);
        choice.setValue(current);
        choice.setMaxWidth(Double.MAX_VALUE);
        return choice;
    }
}
