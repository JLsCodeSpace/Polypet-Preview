package cn.edu.buaa.soft.polypet.plugin.focus;

import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService;
import cn.edu.buaa.soft.polypet.api.service.study.FocusControlService;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.Preferences;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.util.List;
import static cn.edu.buaa.soft.polypet.plugin.focus.FocusPet.*;

/** 在窗口收起、打开设置或任务结束后保留草稿。 */
final class FocusForm {
    private final FocusPet panel;
    private final FocusQueryService focus;
    private final FocusControlService control;
    private final TextField name = new TextField();
    private final TextField minutes = number(25, 3);
    private final Label hint = label("", "muted");
    private final Button start;
    private final VBox duration = new VBox(10);
    private String category = "其他";
    private boolean countUp;

    FocusForm(FocusPet panel, FocusQueryService focus, FocusControlService control) {
        this.control = control;
        this.panel = panel;
        this.focus = focus;
        name.setPromptText("例如，读完第二章");
        name.setTextFormatter(new TextFormatter<>(c -> c.getControlNewText().length() <= 50 ? c : null));
        start = panel.button("开始专注", this::start, "primary", "wide");
        start.setMaxWidth(Double.MAX_VALUE);
        start.setDefaultButton(true);
        name.setOnAction(e -> start.fire());
        minutes.setOnAction(e -> start.fire());
        minutes.textProperty().addListener((o, old, text) -> validate());
    }

    private void start() {
        if (!start.isDisabled()) control.start(name.getText(), category, countUp ? 0 : integer(minutes));
    }

    Node form() {
        var categories = row(6);
        for (String value : List.of("编程", "阅读", "复习", "写作", "其他")) {
            Button choice = panel.button(value, () -> {
                category = value;
                choose(categories, value);
            }, "category");
            grow(choice);
            categories.getChildren().add(choice);
        }
        choose(categories, category);
        var modes = row(4);
        modes.getStyleClass().add("segments");
        for (String value : List.of("倒计时", "正计时")) {
            var mode = panel.button(value, () -> {
                countUp = value.equals("正计时");
                choose(modes, value);
                validate();
            });
            grow(mode);
            modes.getChildren().add(mode);
        }
        choose(modes, countUp ? "正计时" : "倒计时");
        var presets = row(6);
        for (int n : new int[]{25, 45, 60}) {
            Button preset = panel.button(n + " 分钟", () -> minutes.setText("" + n), "category");
            grow(preset);
            presets.getChildren().add(preset);
        }
        minutes.setPrefWidth(60);
        minutes.setMinWidth(60);
        minutes.setAccessibleText("自定义专注分钟，1 至 180");
        presets.getChildren().addAll(minutes, label("分钟", "muted"));
        duration.getChildren().setAll(presets);
        validate();
        VBox card = new VBox(12, row(6, label("专注任务", "section"), label("选填", "muted")),
                name, categories, modes, duration, hint);
        card.getStyleClass().add("sheet");
        return new VBox(12, card, start);
    }

    private void validate() {
        int n = integer(minutes);
        boolean invalid = !countUp && (n < 1 || n > 180);
        start.setDisable(invalid);
        duration.setVisible(!countUp);
        duration.setManaged(!countUp);
        if (!duration.getChildren().isEmpty()) {
            choose((HBox) duration.getChildren().getFirst(), n + " 分钟");
        }
        style(hint, "error", invalid);
        var p = focus.snapshot().preferences();
        hint.setText(invalid ? "请输入 1 到 180 之间的整数分钟" : countUp ?
                "从 00:00 开始，手动结束时保存本轮记录" :
                "休息 " + p.shortBreak() + " 分钟，每完成 " + p.interval() + " 轮休息 " + p.longBreak() + " 分钟");
        start.setText(invalid || countUp ? "开始专注" : "开始专注  ·  " + n + " 分钟");
    }

    Node settings(Runnable back) {
        Preferences p = focus.snapshot().preferences();
        var goal = number(p.goal(), 4);
        var small = number(p.shortBreak(), 2);
        var large = number(p.longBreak(), 2);
        var interval = number(p.interval(), 2);
        var hud = new CheckBox("在桌宠上显示计时");
        hud.setSelected(p.hud());
        Label error = label("每日目标设为 0 即可隐藏目标进度", "muted");
        Button save = panel.button("保存设置", () -> {
            try {
                var prefs = new Preferences(integer(goal), integer(small), integer(large), integer(interval), hud.isSelected());
                control.configure(prefs);
                back.run();
            } catch (IllegalArgumentException e) {
                style(error, "error", true);
                error.setText("请按标注范围填写各项整数");
            }
        }, "primary");
        save.setDefaultButton(true);
        var box = new VBox(14, setting("每日目标", "0–1440 分钟", goal),
                setting("短休息", "1–60 分钟", small), setting("长休息", "1–90 分钟", large),
                setting("长休息间隔", "2–10 轮", interval), hud, error);
        box.getStyleClass().add("sheet");
        return new VBox(14, box, row(8, spacer(), panel.button("取消", back), save));
    }

    private HBox setting(String title, String range, TextField field) {
        field.setAccessibleText(title);
        field.setPrefWidth(86);

        return row(10, new Label(title), spacer(), label(range, "muted"), field);
    }

    private static void choose(HBox box, String value) {
        for (Node child : box.getChildren()) {
            if (child instanceof Button b) style(b, "selected", b.getText().equals(value));
        }
    }

    private static TextField number(int value, int digits) {
        TextField field = new TextField("" + value);
        field.setTextFormatter(new TextFormatter<>(c -> c.getControlNewText().matches("[0-9]{0," + digits + "}") ? c : null));
        field.setOnMouseClicked(e -> field.selectAll());
        return field;
    }

    private static int integer(TextField field) {
        return field.getText().isEmpty() ? -1 : Integer.parseInt(field.getText());
    }
}
