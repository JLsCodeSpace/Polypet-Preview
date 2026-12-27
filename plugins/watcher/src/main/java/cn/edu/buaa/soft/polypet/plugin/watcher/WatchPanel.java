package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.api.service.overlay.CardHandle;
import cn.edu.buaa.soft.polypet.api.service.watcher.WatcherFeed;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.function.Consumer;

/** 监看面板的内部节点。跟随、固定、避让及外部窗口全部交给管理器。 */
final class WatchPanel {
    static final String WATCH_ICON = "M2 12 Q12 -4 22 12 Q12 28 2 12 Z M8 12 A4 4 0 1 0 16 12 A4 4 0 1 0 8 12";
    private final WatcherFeed feed;
    private final Consumer<Runnable> ui;
    private final WatchList list;
    private final VBox root = new VBox(10);
    private final HBox tabs;
    private final Button active, history, pin, fold, settings;
    private final Label title = new Label();
    private boolean live=true, compact, manualFold;
    private CardHandle handle;
    private Runnable onManualSelection = () -> {};
    private String message;

    WatchPanel(WatcherFeed feed, Consumer<Runnable> ui) {
        this.feed=feed;
        this.ui=ui;
        pin=button("跟随中",()->{
            if (handle.following()) handle.pin(); else handle.follow();
            render();
        });
        fold=button("收起",()->{
            onManualSelection.run();
            manualFold=!compact;
            compact=manualFold;
            if (compact && !feed.snapshot().running().isEmpty()) live=true;
            render();
        });
        settings = button("设置", feed::settings);
        active=button("",()->choose(true));
        history=button("",()->choose(false));
        var pair=button("配对码",()->title.setText(feed.copyKey() ? "配对码已复制" : "复制失败"));
        tabs=new HBox(6,button("＋ 新建",feed::create),active,history,pair,
                button("清历史",()->{feed.clearHistory();choose(true);}));
        list=new WatchList(feed,ui,()->choose(true));
        root.getChildren().addAll(tabs, list.view());
        root.setStyle("-fx-font-family:'Microsoft YaHei UI';-fx-font-size:12px;");
    }

    /** 浮层服务不可用时的独立任务窗口。 */
    VBox window() {
        var header = WindowHeader.window(title, WATCH_ICON, fold, settings);
        root.setPadding(new Insets(0, 18, 18, 18));
        VBox.setVgrow(root, Priority.ALWAYS);
        return new VBox(header, root);
    }

    WatchPanel(WatcherFeed feed, Runnable close, Consumer<Runnable> ui) {
        this(feed, ui);
        title.setStyle("-fx-font-weight:bold;-fx-text-fill:#a85e2b;-fx-font-size:14px;");
        title.setMaxWidth(Double.MAX_VALUE);
        title.setMinWidth(0);
        HBox.setHgrow(title, Priority.ALWAYS);
        var header = new HBox(6, title, pin, fold, settings, button("×", close));
        header.setAlignment(Pos.CENTER_LEFT);
        root.getChildren().add(0, header);
        root.setPadding(new Insets(12));
        root.setStyle("-fx-background-color:#f3f0e7;-fx-border-color:#e2ceba;"
                + "-fx-font-family:'Microsoft YaHei UI';-fx-font-size:12px;");
        root.setOnMouseEntered(e -> followLabel());
    }

    private Button button(String text,Runnable task) {
        var b=new Button(text);
        b.setStyle("-fx-background-color:#f4e7d2;-fx-text-fill:#8f4c20;-fx-background-radius:10;-fx-cursor:hand;");
        b.setOnAction(e->ui.accept(task));
        return b;
    }

    VBox root() { return root; }
    Label grip() { return title; }
    void bind(CardHandle handle, Runnable onManualSelection) {
        this.handle=handle;
        this.onManualSelection=onManualSelection;
    }
    void message(String value) { message=value; render(); }

    void open() {
        manualFold=compact=false;
        var snapshot=feed.snapshot();
        select(!snapshot.running().isEmpty() || snapshot.history().isEmpty());
    }

    private void choose(boolean running) {
        onManualSelection.run();
        select(running);
    }

    void select(boolean running) {
        live=running;
        list.reset();
        render();
    }

    void announce(boolean running) {
        if (running && compact) { render(); return; }
        compact=false;
        select(running);
    }

    void autoFold() {
        compact=manualFold || feed.snapshot().fold();
        if (compact && !feed.snapshot().running().isEmpty()) live=true;
        render();
    }

    void followLabel() {
        pin.setManaged(handle!=null);
        pin.setVisible(handle!=null);
        if (handle!=null) pin.setText(handle.following() ? "跟随中" : "跟随");
    }

    void render() {
        var state=feed.snapshot();
        var running=state.running();
        var past=state.history();
        if (live && running.isEmpty() && !past.isEmpty()) live=false;
        var rows=(compact ? !running.isEmpty() : live) ? running : past;
        boolean one=compact && !rows.isEmpty();
        title.setText(!compact ? "帮我盯一下" : running.isEmpty() ? (one ? "最近结果" : "暂无任务")
                : (running.getFirst().pinned() ? "已置顶" : "监看中")+"  ·  "+running.size()+" 项");
        if (message!=null) title.setText(message);
        active.setText("进行中 "+running.size());
        history.setText("历史 "+past.size());
        active.setOpacity(live ? 1 : .65);
        history.setOpacity(live ? .65 : 1);
        followLabel();
        fold.setText(compact ? "展开" : "收起");
        tabs.setVisible(!compact);
        tabs.setManaged(!compact);
        list.render(rows,compact);
        if (handle == null) return;
        root.setPrefSize(368,compact ? (one ? 136 : 54) : 112+83*Math.clamp(rows.size(),1,4));
        root.setMinSize(368,compact ? root.getPrefHeight() : 195);
    }
}
