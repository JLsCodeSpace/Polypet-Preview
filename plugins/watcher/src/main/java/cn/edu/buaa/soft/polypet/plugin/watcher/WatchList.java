package cn.edu.buaa.soft.polypet.plugin.watcher;

import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import java.util.List;
import java.util.function.Consumer;
import cn.edu.buaa.soft.polypet.api.service.watcher.WatcherFeed;

/** 列表只处理节点复用和置顶交互，切页、窗口位置和通知留给上层。 */
final class WatchList {
    private final java.util.Map<String, TaskTile> tiles = new java.util.HashMap<>();
    private final Label empty = new Label();
    private final VBox items = new VBox(7);
    private final ScrollPane scroll = new ScrollPane(items);
    private final WatcherFeed feed;
    private final Consumer<Runnable> ui;
    private final Runnable onChange;

    WatchList(WatcherFeed feed, Consumer<Runnable> ui, Runnable onChange) {
        this.feed=feed;
        this.ui=ui;
        this.onChange=onChange;
        scroll.setFitToWidth(true);
        scroll.setMinHeight(0);
        scroll.setPrefHeight(400);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        VBox.setVgrow(scroll,Priority.ALWAYS);
        empty.setStyle("-fx-text-fill:#7c6553;-fx-padding:10;");
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background-color:transparent;-fx-background:transparent;");
    }

    ScrollPane view() { return scroll; }
    void reset() { scroll.setVvalue(0); }
    void render(List<WatcherFeed.Task> list, boolean compact) {
        boolean one=compact && !list.isEmpty();
        scroll.setVisible(!compact || one);
        scroll.setManaged(!compact || one);
        if (one) list = list.subList(0,1);
        // 仅在排序或切页时替换子节点，避免频繁刷新让按钮在按下和松开间消失。
        var visible = new java.util.ArrayList<javafx.scene.Node>();
        var ids = new java.util.HashSet<String>();
        if (list.isEmpty()) {
            empty.setText("点「＋ 新建」监看进程、文件或目录");
            visible.add(empty);
        }
        for (var row : list) {
            ids.add(row.id());
            var tile = tiles.computeIfAbsent(row.id(), id -> new TaskTile(() -> ui.accept(() -> {
                feed.pin(id);
                onChange.run();
            })));
            var data = new TaskManager.Row(row.id(),row.name(),row.detail(),row.progress(),
                    TaskManager.State.valueOf(row.state()),row.seen());
            tile.show(data, row.curve(), row.pinned(), compact);
            tile.action(row.action()==null ? null : new TaskAction(row.action(),()->ui.accept(()->feed.act(row.id()))));
            visible.add(tile.node());
        }
        tiles.keySet().retainAll(ids);
        if (!items.getChildren().equals(visible)) items.getChildren().setAll(visible);
    }
}
