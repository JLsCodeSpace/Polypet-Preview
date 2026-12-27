package cn.edu.buaa.soft.polypet.plugin.neon;

import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.transform.Scale;
import javafx.stage.Stage;

import java.util.function.Consumer;

/** 动作试播窗口：列出八个表情，把选中的交给 {@code play}。第一次打开时才创建，只在 JavaFX 线程上使用。 */
final class NeonActions {
    private final String character;
    private final Consumer<Gesture> play;
    private Stage panel;

    NeonActions(String character, Consumer<Gesture> play) {
        this.character = character;
        this.play = play;
    }

    /** 打开窗口；已经打开或最小化时把它带回前面。 */
    void open() {
        if (panel == null) {
            panel = new Stage();
            panel.setTitle("百态 · Neon 动作");
            panel.setResizable(false);
            panel.setAlwaysOnTop(true);
            var header = WindowHeader.window("Neon 动作",
                    "M12 2 A10 10 0 1 1 11.99 2 M8 9 V10 M16 9 V10 M8 14 Q12 19 16 14");
            var scene = new Scene(new VBox(header, content(character, play)));
            scene.setOnKeyPressed(event -> {
                if (event.getCode() == KeyCode.ESCAPE) panel.hide();
            });
            WindowFrame.install(panel, scene);
        }
        panel.show();
        panel.setIconified(false);
        panel.toFront();
    }

    /** 关闭窗口；没有打开过时什么也不做。 */
    void close() {
        if (panel != null) panel.close();
    }

    private static VBox content(String character, Consumer<Gesture> play) {
        var hint = new Label("选择一个动作，让" + character + "在桌面上表演。");
        hint.setStyle("-fx-text-fill:#7c6553;-fx-font-size:13px;");
        var grid = new GridPane(10,10);
        int i = 0;
        for (var gesture : Gesture.values()) {
            var button = new Button(gesture.label, thumbnail(gesture));
            button.setContentDisplay(ContentDisplay.TOP);
            button.setGraphicTextGap(6);
            button.setPrefSize(94,108);
            button.setOnAction(e -> play.accept(gesture));
            button.styleProperty().bind(javafx.beans.binding.Bindings
                    .when(button.hoverProperty().or(button.focusedProperty()))
                    .then(tileStyle("#f4e7d2","#bf8559")).otherwise(tileStyle("#fffdf8","#e8dccb")));
            grid.add(button, i%4, i/4);
            i++;
        }
        var body = new VBox(14, hint, grid);
        body.setPadding(new Insets(0, 21, 21, 21));
        body.setStyle("-fx-font-family:'Microsoft YaHei UI';");
        return body;
    }

    private static String tileStyle(String fill,String border) {
        return "-fx-font-size:13px;-fx-text-fill:#3b2a1e;-fx-background-radius:12;"
                + "-fx-border-radius:12;-fx-cursor:hand;-fx-background-color:"+fill+";-fx-border-color:"+border+";";
    }

    // 静态缩略图复用同一套轮廓和动作采样，不单独开动画时钟。
    private static StackPane thumbnail(Gesture gesture) {
        var bird = new Penguin();
        bird.pose(0,0,0,0,0,0,gesture.sample(gesture==Gesture.OPEN ? 1 : .5));
        bird.node().getTransforms().add(new Scale(.31,.31));
        var box = new StackPane(new Group(bird.node()));
        box.setPrefSize(70,65);
        box.setAlignment(Pos.BOTTOM_CENTER);
        box.setMouseTransparent(true);
        return box;
    }
}
