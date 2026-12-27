package cn.edu.buaa.soft.polypet.plugin.watcher;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.util.Collections;
import java.util.List;

/** 每个任务复用一张卡片，心跳只刷新内容，保留鼠标焦点和悬停提示。 */
final class TaskTile {
    private final Label tag = new Label();
    private final Label name = new Label();
    private final Label detail = new Label();
    private final Label percent = new Label();
    private final Canvas curve = new Canvas(66, 18);
    private final Region progress = new Region();
    private final Region fill = new Region();
    private final javafx.beans.property.DoubleProperty fraction = new javafx.beans.property.SimpleDoubleProperty();
    private final Button pin = new Button();
    private final Button action = new Button();
    private final VBox root;

    TaskTile(Runnable onPin) {
        name.setStyle("-fx-font-weight:bold;-fx-text-fill:#3b2a1e;-fx-font-size:13px;");
        name.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(name, Priority.ALWAYS);
        for (var label : List.of(name, detail)) {
            label.setMinWidth(0);
            var tip = new Tooltip();
            tip.textProperty().bind(label.textProperty());
            label.setTooltip(tip);
        }
        for (Region r : List.of(tag, percent, pin)) r.setMinWidth(Region.USE_PREF_SIZE);
        tag.setStyle("-fx-background-color:#f4e7d2;-fx-text-fill:#8f4c20;-fx-padding:2 6;"
                + "-fx-background-radius:6;-fx-font-size:11px;");
        pin.setOnAction(e -> onPin.run());
        action.setMinWidth(Region.USE_PREF_SIZE);
        action.setStyle("-fx-cursor:hand;-fx-padding:2 7;-fx-background-radius:7;"
                + "-fx-text-fill:#79401c;-fx-background-color:#f4e7d2;");
        HBox title = new HBox(7, tag, name, curve, percent, action, pin);
        title.setAlignment(Pos.CENTER_LEFT);
        progress.setStyle("-fx-background-color:#ebdfcd;-fx-background-radius:4;");
        fill.setStyle("-fx-background-color:#b86d3a;-fx-background-radius:4;");
        fill.maxWidthProperty().bind(progress.widthProperty().multiply(fraction));
        var track = new javafx.scene.layout.StackPane(progress, fill);
        track.setAlignment(Pos.CENTER_LEFT);
        track.setMinHeight(6);
        track.setPrefHeight(6);
        track.setMaxHeight(6);
        track.visibleProperty().bind(progress.visibleProperty());
        track.managedProperty().bind(track.visibleProperty());
        root = new VBox(5, title, detail, track);
        root.setAlignment(Pos.CENTER_LEFT);
        root.setMinWidth(0);
        root.setPadding(new Insets(7,10,7,10));
    }

    VBox node() { return root; }

    void action(TaskAction task) {
        visible(action, task != null);
        if (task != null) {
            action.setText(task.label());
            action.setOnAction(e -> task.run().run());
        } else action.setOnAction(null);
    }

    void show(TaskManager.Row row, List<Double> values, boolean pinned, boolean compact) {
        String color = switch (row.state()) {
            case PARTIAL -> "#976009";
            case ERROR -> "#b33e2e";
            case SUCCESS, ENDED -> "#327247";
            case LOST, STOPPED, PAUSED -> "#796968";
            default -> "#925023";
        };
        tag.setText(row.source());
        name.setText(row.name());
        detail.setText(row.detail());
        detail.setStyle("-fx-text-fill:" + color);
        boolean measured = row.active() && row.progress() >= 0;
        percent.setText(measured ? (int)Math.floor(row.progress()*100 + 1e-9) + "%" : "");
        percent.setStyle("-fx-font-weight:bold;-fx-text-fill:" + color);
        visible(percent, measured);
        visible(progress, measured);
        if (measured) fraction.set(row.progress());
        visible(pin, row.active() && !compact);
        pin.setText(pinned ? "已置顶" : "置顶");
        pin.setAccessibleText((pinned ? "取消置顶 " : "置顶 ") + row.name());
        pin.setStyle("-fx-cursor:hand;-fx-padding:2 7;-fx-background-radius:7;"
                + (pinned ? "-fx-text-fill:white;-fx-background-color:#a85e2b;"
                          : "-fx-text-fill:#8f4c20;-fx-background-color:#f4e7d2;"));
        root.setStyle("-fx-background-radius:11;-fx-border-radius:11;-fx-background-color:#fffaf1;"
                + "-fx-border-color:" + (pinned ? "#cc925f" : "transparent"));
        root.setMinHeight(compact ? 72 : 76);
        visible(curve, values.size() > 1);
        if (values.size() > 1) paint(values, color);
    }

    private static void visible(javafx.scene.Node node, boolean show) {
        node.setVisible(show);
        node.setManaged(show);
    }

    private void paint(List<Double> values, String color) {
        var pen = curve.getGraphicsContext2D();
        pen.clearRect(0,0,curve.getWidth(),curve.getHeight());
        pen.setStroke(Color.web(color));
        pen.setLineWidth(1.8);
        double low = Collections.min(values);
        double range = Math.max(1e-12, Collections.max(values) - low);
        pen.beginPath();
        for (int i=0; i<values.size(); i++) {
            double y = 16-14*(values.get(i)-low)/range;
            if (i == 0) pen.moveTo(1,y);
            else pen.lineTo(1+(curve.getWidth()-2)*i/(values.size()-1),y);
        }
        pen.stroke();
    }
}
