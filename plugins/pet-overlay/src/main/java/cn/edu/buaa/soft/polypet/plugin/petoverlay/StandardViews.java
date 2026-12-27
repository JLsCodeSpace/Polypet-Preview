package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** 标准内容的外观和交互都由管理器维护。 */
final class StandardViews {
    private static final String PANEL = "-fx-font-family:'Microsoft YaHei UI';-fx-font-size:12px;"
            + "-fx-background-color:#fff8ea;-fx-border-color:#dcbd97;-fx-padding:6 10;"
            + "-fx-background-radius:9;-fx-border-radius:9;-fx-text-fill:#8f4c20;";
    private final Label text = new Label();
    private final ProgressBar bar = new ProgressBar();

    Node status(OverlayEntry entry) {
        var box = new VBox(2,text,bar);
        box.setStyle(PANEL);
        box.setAlignment(Pos.CENTER);
        text.setStyle("-fx-text-fill:#8f4c20;-fx-font-weight:bold;");
        text.setMaxWidth(220);
        bar.setPrefSize(80,4);
        box.setOnMouseClicked(e -> {
            if (e.isStillSincePress() && e.getButton()==javafx.scene.input.MouseButton.PRIMARY
                    && entry.value() instanceof OverlayStatus s && s.action()!=null) {
                entry.dispatch(s.action());
                e.consume();
            }
        });
        return box;
    }

    void update(OverlayStatus state) {
        text.setText(state.text());
        bar.setVisible(state.progress() >= 0);
        bar.setManaged(bar.isVisible());
        bar.setProgress(state.progress());
    }

    static Button button(String title, Runnable task) {
        var b = new Button(title);
        b.setStyle(PANEL+"-fx-cursor:hand;");
        b.setOnAction(e -> task.run());
        return b;
    }

    static Node notice(OverlayEntry entry, Notice n) {
        var title = new Label(n.title());
        title.setStyle("-fx-font-weight:bold;-fx-text-fill:" + switch (n.level()) {
            case ERROR -> "#af3925";
            case SUCCESS -> "#36764a";
            default -> "#8f4c20";
        });
        title.setMaxWidth(265);
        HBox.setHgrow(title, Priority.ALWAYS);
        var header = new HBox(7,title,button("×",entry::dispose));
        header.setAlignment(Pos.CENTER_LEFT);
        var root = new VBox(4,header);
        root.setStyle(PANEL);
        root.setPrefWidth(328);
        if (!n.body().isBlank()) {
            var body = new Label(n.body());
            body.setWrapText(true);
            body.setMaxWidth(300);
            root.getChildren().add(body);
        }
        var actions = new FlowPane(5,3);
        actions.setPrefWrapLength(302);
        for (var a : n.actions()) {
            actions.getChildren().add(button(a.label(),()->entry.dispatch(()->{
                try { a.run().run(); } finally { entry.dispose(); }
            })));
        }
        if (entry.merged()>1) actions.getChildren().add(new Label("共 "+entry.merged()+" 项"));
        if (!actions.getChildren().isEmpty()) root.getChildren().add(actions);
        return root;
    }
}
