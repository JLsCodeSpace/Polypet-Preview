package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.geometry.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** 独立设置视图。保存和持久化交给调用方，便于将来嵌入控制中心。 */
final class WatcherSettingsPane {
    private final Stage stage = new Stage();
    private final Label connection = new Label();
    private final Label feedback = new Label();
    private final Button save = button("保存设置");
    private final VBox content = new VBox(12);
    private final List<Button> tabs = new ArrayList<>();
    private final List<VBox> pages = new ArrayList<>();

    WatcherSettingsPane(WatcherSettings s, Consumer<WatcherSettings> commit,
                        Function<ResultFeedback.Reaction,String> preview) {
        var downloads = toggle("浏览器下载", s.downloads());
        var commands = toggle("命令行任务", s.commands());
        var oj = toggle("OJ 评测提醒",s.judge());
        var acc = toggle("Accoding",s.accoding());
        var luogu = toggle("洛谷",s.luogu());
        var xiji = toggle("希冀 · 手动点选与单页监测",s.xiji());
        for (var child : List.of(acc,luogu,xiji)) child.disableProperty().bind(oj.selectedProperty().not());
        var follow = toggle("面板跟随桌宠",s.follow());
        var fold = toggle("移开鼠标后自动收起",s.fold());
        var hide = toggle("全部结束后自动隐藏",s.hide());
        var delay = new Spinner<Integer>(2,60,s.delay());
        delay.setPrefWidth(92);
        var stall=toggle("进度停滞提醒",s.stallSeconds()>0);
        var seconds=new Spinner<Integer>(10,3600,s.stallSeconds()==0 ? 60 : s.stallSeconds(),5);
        seconds.setPrefWidth(100);
        seconds.disableProperty().bind(stall.selectedProperty().not());
        var success = toggle("成功或文字变化时提醒",s.success());
        var failure = toggle("失败、部分通过或同步中断时提醒",s.failure());
        var reactions = toggle("桌宠动作",s.reactions());
        var sound = toggle("结果提示音",s.sound());
        var mode = new ComboBox<WatcherSettings.Mode>();
        // 显示文案与配置枚举名分离，改中文标签时无需迁移旧配置。
        mode.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(WatcherSettings.Mode m) { return m==null ? "" : m.label(); }
            @Override public WatcherSettings.Mode fromString(String label) {
                return java.util.Arrays.stream(WatcherSettings.Mode.values()).filter(m->m.label().equals(label))
                        .findFirst().orElse(WatcherSettings.Mode.PANEL);
            }
        });
        mode.getItems().setAll(WatcherSettings.Mode.values());
        mode.setValue(s.mode());
        mode.setPrefWidth(140);
        mode.setStyle("-fx-background-color:#f4e7d2;-fx-background-radius:8;");
        var only = mode.valueProperty().isEqualTo(WatcherSettings.Mode.ACTION);
        reactions.disableProperty().bind(only);
        sound.disableProperty().bind(only);
        var help = note("");
        Runnable describe = () -> help.setText(switch (mode.getValue()) {
            case PANEL -> "新任务和结果自动展开。可在显示页设置收起时间。";
            case BUBBLE -> "结果或停滞提醒短暂显示为气泡，鼠标悬停可保留。";
            case ACTION -> "只播放动作，不弹窗、不响铃。请保持桌宠可见。";
        });
        mode.valueProperty().addListener((v,a,b) -> describe.run());
        describe.run();
        var copy = button("复制配对码");
        copy.setOnAction(e -> copyKey.run());
        connection.setStyle("-fx-text-fill:#8f4c20;-fx-font-size:12px;");
        page("监测","监测来源","浏览器每分钟同步设置，配对后可在扩展中授权。",
                group(row(connection,copy)),group(downloads,commands),group(oj,acc,luogu,xiji));
        page("显示","面板显示","拖动标题可暂时解除跟随，点击「跟随」恢复。",
                group(follow,fold,hide,row(new Label("等待时间（秒）"),delay)),
                group(stall,row(new Label("无进度更新（秒）"),seconds),
                        note("适用于下载、命令阶段与评测。每次停滞只提醒一次。")));
        FlowPane samples = new FlowPane(8,8);
        for (var reaction : ResultFeedback.Reaction.values()) {
            var test = button(reaction.label);
            test.setOnAction(e -> feedback.setText(preview.apply(reaction)));
            samples.getChildren().add(test);
        }
        page("提醒","提醒方式","各模式均保留任务历史。关闭某类结果提醒后，该类结果静默记录。",
                group(row(new Label("通知方式"),mode),help), group(success,failure,reactions,sound),
                group(new Label("试播桌宠动作"),samples));
        var enable=button("复制启用命令");
        var disable=button("复制卸载命令");
        enable.setOnAction(e -> copyCommand("Import-Module .\\plugins\\watcher\\PetWatch.psm1"));
        disable.setOnAction(e -> copyCommand("Remove-Module PetWatch"));
        page("终端","终端接入","在项目根目录打开 PowerShell，粘贴启用命令并回车。",
                group(row(new Label("当前 PowerShell 窗口"),enable),
                        note("需要安装 Python。支持脚本、pip install、git clone、npm install 等。")),
                group(row(new Label("恢复原命令"),disable),
                        note("也可直接关闭终端。不会修改系统配置或其他窗口。")),
                note("只想监看一次？在命令前加 .\\pet.cmd 即可。"));
        VBox side = new VBox(9);
        side.setPadding(new Insets(24,12,18,12));
        side.setPrefWidth(150);
        side.setStyle("-fx-background-color:#f4e7d2;-fx-background-radius:12;");
        Label brand = new Label("帮我盯一下");
        brand.setStyle("-fx-font-weight:bold;-fx-font-size:17px;-fx-text-fill:#8f4c20;-fx-padding:0 10 18 10;");
        side.getChildren().add(brand);
        side.getChildren().addAll(tabs);
        Region gap = new Region();
        VBox.setVgrow(gap,Priority.ALWAYS);
        side.getChildren().addAll(gap,note("  百态   /   1.0 候选版"));
        save.setStyle("-fx-background-color:#a85e2b;-fx-text-fill:white;-fx-background-radius:8;-fx-padding:7 16;");
        save.setOnAction(e -> {
            save.setDisable(true);
            feedback.setText("正在保存…");
            commit.accept(new WatcherSettings(downloads.isSelected(),commands.isSelected(),oj.isSelected(),
                    acc.isSelected(),luogu.isSelected(),xiji.isSelected(),follow.isSelected(),fold.isSelected(),
                    hide.isSelected(),success.isSelected(),failure.isSelected(),sound.isSelected(),delay.getValue(),
                    reactions.isSelected(),mode.getValue(),stall.isSelected() ? seconds.getValue() : 0));
        });
        var head = WindowHeader.window("监看设置", WindowHeader.SETTINGS_ICON);
        VBox.setVgrow(content,Priority.ALWAYS);
        VBox body = new VBox(10, content, row(feedback, save));
        body.setPadding(new Insets(0, 4, 0, 20));
        HBox.setHgrow(body, Priority.ALWAYS);
        var main = new HBox(side, body);
        main.setPadding(new Insets(0, 18, 18, 18));
        VBox.setVgrow(main, Priority.ALWAYS);
        VBox root = new VBox(head, main);
        root.setStyle("-fx-font-family:'Microsoft YaHei UI';-fx-font-size:13px;-fx-text-background-color:#3b2a1e;"
                + "-fx-accent:#a85e2b;-fx-focus-color:#a85e2b;");
        stage.setResizable(false);
        WindowFrame.install(stage, new Scene(root, 654, 555));
        stage.setTitle("百态 · 监看设置");
        stage.setAlwaysOnTop(true);
        select(0);
    }

    private void copyCommand(String command) {
        var clip=new javafx.scene.input.ClipboardContent();
        clip.putString(command);
        feedback.setText(javafx.scene.input.Clipboard.getSystemClipboard().setContent(clip)
                ? "已复制，请在 PowerShell 中粘贴运行" : "复制失败");
    }

    boolean visible() { return stage.isShowing(); }
    private Runnable copyKey = () -> {};
    void open(java.util.function.BooleanSupplier copy, SettingsStore store) {
        copyKey = () -> { feedback.setText(copy.getAsBoolean() ? "已复制配对码" : "复制失败"); };
        feedback.setText(store.warning());
        refresh(store);
        stage.show();
        stage.setIconified(false);
        stage.toFront();
    }

    void refresh(SettingsStore store) { connection.setText(store.connection()); }
    void saved(boolean ok) {
        save.setDisable(false);
        feedback.setText(ok ? "已保存，浏览器将在下次同步时应用" : "保存失败，请检查数据目录");
    }
    void close() { stage.close(); }
    private void page(String name, String title, String hint, Region... groups) {
        int index = tabs.size();
        Button tab = button(name);
        tab.setMaxWidth(Double.MAX_VALUE);
        tab.setOnAction(e -> select(index));
        tabs.add(tab);
        Label heading = new Label(title);
        heading.setStyle("-fx-font-size:17px;-fx-font-weight:bold;-fx-text-fill:#3b2a1e;");
        VBox box = new VBox(10,heading,note(hint));
        box.getChildren().addAll(groups);
        pages.add(box);
    }
    private void select(int index) {
        content.getChildren().setAll(pages.get(index));
        for (int i=0;i<tabs.size();i++) {
            var b=tabs.get(i);
            boolean selected=i==index;
            b.setStyle("-fx-background-radius:8;-fx-alignment:center-left;-fx-padding:6 12;-fx-font-size:18px;"
                    + "-fx-text-fill:#a85e2b;-fx-background-color:"+(selected?"rgba(168,93,42,0.12)":"transparent"));
        }
    }
    private static Label note(String text) {
        Label l=new Label(text);
        l.setStyle("-fx-text-fill:#7c6553;-fx-font-size:12px;");
        return l;
    }
    private static Button button(String text) {
        Button b=new Button(text);
        b.setStyle("-fx-background-radius:8;-fx-background-color:#f4e7d2;-fx-text-fill:#8f4c20;-fx-cursor:hand;");
        return b;
    }
    private static HBox row(Region left, Region right) {
        Region spacer=new Region();
        HBox.setHgrow(spacer,Priority.ALWAYS);
        HBox box=new HBox(6,left,spacer,right);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setMinHeight(34);
        return box;
    }
    private static VBox group(Region... controls) {
        VBox box=new VBox(3,controls);
        box.setStyle("-fx-background-color:#fffaf1;-fx-padding:10 14;-fx-background-radius:14;");
        return box;
    }
    private static ToggleButton toggle(String label,boolean selected) {
        ToggleButton b=new ToggleButton();
        b.setAccessibleText(label);
        b.setMaxWidth(Double.MAX_VALUE);
        b.setStyle("-fx-padding:2 0;-fx-background-color:transparent;-fx-cursor:hand;");
        Region thumb=new Region();
        thumb.setMinSize(16,16);
        thumb.setMaxSize(16,16);
        thumb.setStyle("-fx-background-color:white;-fx-background-radius:8;");
        StackPane track=new StackPane(thumb);
        track.setMinSize(36,20);
        track.setMaxSize(36,20);
        Label name=new Label(label);
        name.setStyle("-fx-font-size:13.5px;-fx-text-fill:#3b2a1e;");
        HBox line=row(name,track);
        line.prefWidthProperty().bind(b.widthProperty().subtract(4));
        line.setMouseTransparent(true);
        b.setGraphic(line);
        Runnable paint=()->{
            track.setStyle("-fx-padding:2;-fx-background-radius:10;-fx-background-color:"+
                    (b.isSelected()?"#a85e2b":"rgba(168,94,43,0.25)"));
            StackPane.setAlignment(thumb,b.isSelected()?Pos.CENTER_RIGHT:Pos.CENTER_LEFT);
        };
        b.selectedProperty().addListener((v,o,n)->paint.run());
        b.setSelected(selected);
        paint.run();
        return b;
    }
}
