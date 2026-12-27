package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.shape.SVGPath;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.Base64;

/** 便签的共用控件和窗口尺寸。样式资源始终经输入流读取。 */
final class NoteStyle {
    static final String NOTE_ICON = "M5 2 H19 Q22 2 22 5 V14 L14 22 H5 Q2 22 2 19 V5 Q2 2 5 2 Z "
            + "M14 22 V17 Q14 14 17 14 H22 M7 8 H16 M7 12 H11";

    private NoteStyle() {
    }

    static String load(Logger logger) {
        try (var stream = NoteStyle.class.getResourceAsStream("window-notes.css")) {
            if (stream != null) {
                return "data:text/css;base64," + Base64.getEncoder().encodeToString(stream.readAllBytes());
            }
        } catch (IOException ignored) {
            // 继续使用平台样式。
        }
        logger.warn("窗口便签样式不可用，已使用默认样式");
        return null;
    }

    static void decorate(Region root, String css, String style) {
        root.getStyleClass().addAll("notes", style);
        if (css != null) {
            root.getStylesheets().add(css);
        }
    }

    static Label label(String text, String style) {
        var label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    static Button button(NotesSession session, String text, String style, Runnable onClick) {
        var button = new Button(text);
        button.getStyleClass().add(style);
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setOnAction(event -> session.ui(onClick));
        return button;
    }

    static Region spacer() {
        var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        return space;
    }

    static HBox row(double spacing, Node... nodes) {
        var box = new HBox(spacing, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    static Node icon() {
        var path = new SVGPath();
        path.setContent(NOTE_ICON);
        path.getStyleClass().add("note-icon");
        return path;
    }

    static Stage stage(String title, Pane root, double width, double height) {
        var stage = new Stage();
        stage.setTitle("Polypet · " + title);
        var area = Screen.getPrimary().getVisualBounds();
        stage.setResizable(false);
        WindowFrame.install(stage, new Scene(root,
                Math.min(width, area.getWidth()), Math.min(height, area.getHeight())));
        return stage;
    }

    static void show(Stage stage) {
        if (!stage.isShowing()) {
            stage.show();
            stage.centerOnScreen();
        }
        stage.setIconified(false);
        stage.toFront();
        stage.requestFocus();
    }

    static ScrollPane scroll(Node content) {
        var pane = new ScrollPane(content);
        pane.setFitToWidth(true);
        pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        pane.setMinSize(0, 0);
        return pane;
    }
}
