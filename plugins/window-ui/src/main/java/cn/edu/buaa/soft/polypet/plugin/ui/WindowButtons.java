package cn.edu.buaa.soft.polypet.plugin.ui;

import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

/** 右侧菱形窗口按钮。关闭走系统关闭请求，最小化只改变窗口状态。与系统标题栏一样不参与 Tab 焦点，避免窗口打开时误按空格触发。 */
final class WindowButtons {
    private WindowButtons() {}

    static HBox create(boolean minimizable) {
        var buttons = new HBox(3);
        buttons.getStyleClass().add("window-buttons");
        if (minimizable) {
            var minimize = control("最小化", "window-minimize", "M0 0 H11");
            minimize.setOnAction(event -> {
                if (buttons.getScene().getWindow() instanceof Stage stage) stage.setIconified(true);
            });
            buttons.getChildren().add(minimize);
        }
        var close = control("关闭", "window-close", "M0 0 L10 10 M10 0 L0 10");
        close.setOnAction(event -> {
            var window = buttons.getScene().getWindow();
            window.fireEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSE_REQUEST));
        });
        buttons.getChildren().add(close);
        return buttons;
    }

    private static Button control(String name, String style, String symbol) {
        var diamond = new Rectangle(22, 22);
        diamond.setRotate(45);
        diamond.setArcWidth(10);
        diamond.setArcHeight(10);
        diamond.getStyleClass().add("window-diamond");
        var mark = new SVGPath();
        mark.setContent(symbol);
        mark.getStyleClass().add("window-mark");
        var graphic = new StackPane(diamond, mark);
        graphic.setMouseTransparent(true);
        var button = new Button("", graphic);
        button.getStyleClass().addAll("window-control", style);
        button.setFocusTraversable(false);
        button.setAccessibleText(name);
        button.setTooltip(new Tooltip(name));
        return button;
    }
}
