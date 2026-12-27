package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.util.List;
import java.util.Locale;

/** 进程选择器只展示程序名、PID 和运行时长。枚举和采样都交给后台。 */
final class LocalPicker {
    private final Stage stage = new Stage();
    private final TextField filter = new TextField();
    private final ListView<ProcessWatch.Choice> choices = new ListView<>();
    private final Label status = new Label();
    private final Button start = button("开始监看");
    private final Button refresh = button("刷新");
    private final LocalMonitor monitor;
    private final FilePicker files;
    private final TabPane tabs=new TabPane();
    private final Runnable show;
    private List<ProcessWatch.Choice> all = List.of();

    LocalPicker(LocalMonitor monitor, Runnable show) {
        this.monitor=monitor;
        this.show=show;
        stage.setAlwaysOnTop(true);
        stage.setTitle("百态 · 新建监看");
        stage.setMinWidth(460);
        stage.setMinHeight(390);
        var heading = WindowHeader.form("新建监看", WatchPanel.WATCH_ICON);
        filter.setPromptText("输入程序名或 PID，例如 python");
        filter.textProperty().addListener((v,a,b) -> applyFilter());
        HBox.setHgrow(filter,Priority.ALWAYS);
        refresh.setOnAction(e -> reload());
        choices.setPlaceholder(new Label("没有可选进程，请更换搜索词或刷新"));
        choices.setStyle("-fx-background-radius:10;-fx-padding:3;-fx-control-inner-background:#fffaf1;");
        choices.setCellFactory(v -> new ListCell<>() {
            @Override protected void updateItem(ProcessWatch.Choice item,boolean empty) {
                super.updateItem(item,empty);
                setText(empty ? null : item+"    ·    已运行 "+item.age());
                setPrefHeight(34);
            }
        });
        start.disableProperty().bind(choices.getSelectionModel().selectedItemProperty().isNull());
        start.setOnAction(e -> begin(new ProcessWatch(choices.getSelectionModel().getSelectedItem())));
        var tools = new HBox(10,filter,refresh);
        tools.setAlignment(Pos.CENTER_LEFT);
        var footer = new HBox(10,status,start);
        HBox.setHgrow(status,Priority.ALWAYS);
        status.setMaxWidth(Double.MAX_VALUE);
        footer.setAlignment(Pos.CENTER_LEFT);
        var processes=new VBox(12,tools,choices,footer);
        processes.setPadding(new Insets(10,0,0,0));
        files=new FilePicker(stage,this::begin);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getStyleClass().add("window-tabs");
        tabs.getTabs().addAll(new Tab("正在运行的进程",processes),new Tab("文件与目录",files.view()));
        VBox.setVgrow(tabs,Priority.ALWAYS);
        var root = new VBox(heading, tabs);
        VBox.setVgrow(choices,Priority.ALWAYS);
        VBox.setMargin(tabs, new Insets(0, 20, 20, 20));
        root.setStyle("-fx-background-color:#f3f0e7;-fx-font-family:'Microsoft YaHei UI';"
                + "-fx-font-size:13px;-fx-text-background-color:#3b2a1e;-fx-accent:#a85e2b;-fx-focus-color:#a85e2b;");
        WindowFrame.install(stage, new Scene(root, 490, 484));
    }

    static Button button(String label) {
        var b = new Button(label);
        b.setStyle("-fx-background-radius:9;-fx-background-color:#a85e2b;-fx-text-fill:white;"
                + "-fx-cursor:hand;-fx-padding:6 14;");
        return b;
    }

    void open() {
        stage.show();
        stage.setIconified(false);
        stage.toFront();
        if (tabs.getSelectionModel().getSelectedIndex()==0) filter.requestFocus();
        reload();
    }

    private void begin(LocalWatch watch) {
        monitor.start(watch, message -> {
            if (!message.isEmpty()) {
                if (watch.folder()!=null) files.error(message);
                else status.setText(message);
            }
            else { stage.hide(); show.run(); }
        });
    }

    private void reload() {
        refresh.setDisable(true);
        choices.getItems().clear();
        all=List.of();
        status.setText("正在读取进程…");
        monitor.list(list -> {
            refresh.setDisable(false);
            all=list;
            applyFilter();
        });
    }

    private void applyFilter() {
        String search=filter.getText().trim().toLowerCase(Locale.ROOT);
        choices.getItems().setAll(all.stream().filter(p -> p.toString().toLowerCase(Locale.ROOT)
                .contains(search)).toList());
        status.setText(choices.getItems().size()+" 项可选，停止监看不会结束进程");
    }

    void close() { stage.close(); }
}
