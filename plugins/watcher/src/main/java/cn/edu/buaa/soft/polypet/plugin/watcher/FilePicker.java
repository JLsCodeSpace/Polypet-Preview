package cn.edu.buaa.soft.polypet.plugin.watcher;

import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import java.nio.file.Path;
import java.util.function.Consumer;

/** 文件规则表单只校验输入，磁盘读写与目录枚举由采样器处理。 */
final class FilePicker {
    private final ComboBox<FileWatch.Rule> rule=new ComboBox<>();
    private final TextField path=new TextField();
    private final TextField value=new TextField();
    private final Label hint=new Label();
    private final Label message=new Label();
    private final Label unit=new Label();
    private final HBox parameter=new HBox(12,unit,value);
    private final VBox form;

    FilePicker(Stage owner,Consumer<LocalWatch> begin) {
        rule.getItems().setAll(FileWatch.Rule.values());
        rule.setMaxWidth(Double.MAX_VALUE);
        rule.setStyle("-fx-background-color:#f4e7d2;-fx-background-radius:9;-fx-padding:3;");
        for (var field:java.util.List.of(value,path))
            field.setStyle("-fx-background-color:#fffaf1;-fx-border-color:#dec8ae;-fx-border-radius:8;"
                    + "-fx-background-radius:8;-fx-padding:7 9;");
        parameter.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        value.setPrefWidth(132);
        path.setPromptText("输入完整路径，也可填写尚未生成的文件");
        HBox.setHgrow(path,Priority.ALWAYS);
        var browse=LocalPicker.button("浏览…");
        browse.setOnAction(e -> {
            var target=rule.getValue()==FileWatch.Rule.EXTENSION
                    ? new DirectoryChooser().showDialog(owner) : new FileChooser().showOpenDialog(owner);
            if (target!=null) path.setText(target.getAbsolutePath());
        });
        hint.setWrapText(true);
        hint.setStyle("-fx-text-fill:#785c45;");
        message.setWrapText(true);
        message.setStyle("-fx-text-fill:#b33e2e;");
        var start=LocalPicker.button("开始监看");
        start.setOnAction(e -> {
            try {
                var type=rule.getValue();
                long limit=type==FileWatch.Rule.SIZE || type==FileWatch.Rule.STABLE
                        ? Long.parseLong(value.getText().strip()) : 0;
                begin.accept(new FileWatch(Path.of(path.getText().strip().replaceAll("^\\\"|\\\"$","")),
                        type,limit,type==FileWatch.Rule.EXTENSION ? value.getText() : ""));
            } catch (NumberFormatException invalid) { error("请填写一个整数"); }
            catch (java.nio.file.InvalidPathException invalid) { error("路径格式不正确"); }
            catch (IllegalArgumentException invalid) { error(invalid.getMessage()); }
        });
        var spacer=new Region();
        VBox.setVgrow(spacer,Priority.ALWAYS);
        form=new VBox(12,new Label("提醒条件"),rule,new HBox(8,path,browse),parameter,hint,spacer,message,start);
        form.setPadding(new Insets(10,0,0,0));
        rule.setOnAction(e -> describe());
        rule.setValue(FileWatch.Rule.STABLE);
        describe();
    }

    VBox view() { return form; }
    void error(String text) { message.setText(text); }

    private void describe() {
        message.setText("");
        String initial=switch (rule.getValue()) {
            case SIZE -> "1024";
            case STABLE -> "10";
            case EXTENSION -> "zip";
            default -> "";
        };
        value.setText(initial);
        unit.setText(switch (rule.getValue()) {
            case SIZE -> "文件大小（KiB）";
            case STABLE -> "稳定时长（秒）";
            default -> "指定后缀";
        });
        parameter.setManaged(!initial.isEmpty());
        parameter.setVisible(parameter.isManaged());
        hint.setText(switch (rule.getValue()) {
            case APPEAR -> "填写文件的完整路径。若文件已存在，会立即提醒。";
            case DELETE -> "选择已有文件。文件消失时提醒，监看不会删除任何文件。";
            case CHANGE -> "选择已有文件。大小、修改时间或文件标识变化时提醒。";
            case SIZE -> "输入大小阈值（KiB）。支持等待新文件到达指定大小。";
            case STABLE -> "输入连续未变化的秒数（2 至 86400）。只比较文件大小和修改时间，暂停写入也可能触发提醒。";
            case EXTENSION -> "选择目录，填写一个后缀。只看直接子文件，忽略首次扫描已有的文件。目录上限 4096 项。";
        });
    }
}
