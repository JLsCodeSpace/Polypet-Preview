package cn.edu.buaa.soft.polypet.plugin.petwindow;

import javafx.collections.ListChangeListener;
import javafx.geometry.Dimension2D;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.paint.Color;
import javafx.scene.transform.Scale;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 桌宠的窗口：透明、无边框、始终在最前，不在任务栏上显示，并负责摆放位置。只在 JavaFX 线程上使用。
 *
 * <p>不占任务栏的做法：给它一个看不见的 UTILITY 窗口当所属窗口，Windows 不为有所属窗口的窗口显示任务栏按钮。
 * 位置记成 {@link Placement}，比例与坐标的换算交给 {@link DockArea}；屏幕增减、分辨率或任务栏变化时按同一比例重新摆放。
 */
final class PetWindow {

    private final Stage owner = new Stage(StageStyle.UTILITY);
    private final Stage stage = new Stage(StageStyle.TRANSPARENT);
    private final double width;
    private final double height;
    private final double baseline;
    private final FileDropController fileDrops;
    private final ListChangeListener<Screen> screensChanged = change -> place();
    private Placement placement = Placement.DEFAULT;

    /**
     * @param title          窗口标题（任务管理器等处可见）
     * @param content        按角色包原尺寸摆好的内容（精灵和 hud）
     * @param cell           角色包的格子尺寸
     * @param baseline       角色包的脚底基线
     * @param scale          显示倍数
     * @param stylesheet     界面样式表的地址，可以为 {@code null}
     * @param onCloseRequest 用户按 Alt+F4 等方式要求关闭时执行（桌宠只隐藏，不真的关闭）
     * @param fileDrops      外部文件拖放的接收者注册与反馈
     */
    PetWindow(String title, Parent content, Dimension2D cell, double baseline, double scale, String stylesheet,
              Runnable onCloseRequest, FileDropController fileDrops) {
        Objects.requireNonNull(onCloseRequest, "关闭请求");
        this.fileDrops = Objects.requireNonNull(fileDrops, "文件拖放");
        width = Math.ceil(cell.getWidth() * scale);
        height = Math.ceil(cell.getHeight() * scale);
        this.baseline = baseline * scale;
        content.getTransforms().add(new Scale(scale, scale, 0, 0));
        Scene scene = new Scene(new Group(content), width, height, Color.TRANSPARENT);
        if (stylesheet != null) {
            scene.getStylesheets().add(stylesheet);
        }
        owner.setOpacity(0);
        owner.setWidth(1);
        owner.setHeight(1);
        owner.setX(-10_000);
        owner.setY(-10_000);
        stage.initOwner(owner);
        stage.setTitle(title);
        stage.setScene(scene);
        stage.setResizable(false);
        stage.setAlwaysOnTop(true);
        stage.setOnCloseRequest(event -> {
            event.consume();
            onCloseRequest.run();
        });
    }

    void rename(String name) { stage.setTitle("Polypet · " + name); }

    /** 按位置比例摆好后显示，并开始跟随屏幕变化。 */
    void open(Placement initial) {
        placement = Objects.requireNonNull(initial, "位置");
        fileDrops.attach(stage.getScene());
        Screen.getScreens().addListener(screensChanged);
        owner.show();
        show();
    }

    /** 关闭窗口和它的所属窗口，不再跟随屏幕变化。 */
    void close() {
        Screen.getScreens().removeListener(screensChanged);
        fileDrops.detach(stage.getScene());
        stage.hide();
        owner.hide();
    }

    /** 显示窗口；已显示时什么也不做。 */
    void show() {
        if (!stage.isShowing()) {
            place();
            stage.show();
        }
    }

    /** 隐藏窗口；已隐藏时什么也不做。 */
    void hide() {
        fileDrops.cancel();
        stage.hide();
    }

    boolean isShowing() {
        return stage.isShowing();
    }

    /** 窗口左上角的横坐标。 */
    double x() {
        return stage.getX();
    }

    /** 窗口左上角的纵坐标。 */
    double y() {
        return stage.getY();
    }

    /** 拖动中：把左上角移到 ({@code x}, {@code y}) 附近，整只桌宠留在基准点所在屏幕的可见区域内。 */
    void moveTo(double x, double y) {
        Point2D allowed = areaOf(screenUnder(x + width / 2, y + baseline)).clamp(x, y);
        stage.setX(allowed.getX());
        stage.setY(allowed.getY());
    }

    /** 松手后：按当前位置算出新的位置比例并记住，返回给调用方保存。 */
    Placement settle() {
        Screen screen = screenUnder(stage.getX() + width / 2, stage.getY() + baseline);
        placement = areaOf(screen).placementOf(orderedScreens().indexOf(screen), stage.getX(), stage.getY());
        place();
        return placement;
    }

    private void place() {
        List<Screen> screens = orderedScreens();
        Screen screen = placement.screen() < screens.size() ? screens.get(placement.screen()) : screens.getFirst();
        Point2D corner = areaOf(screen).cornerOf(placement);
        stage.setX(corner.getX());
        stage.setY(corner.getY());
        stage.setWidth(width);
        stage.setHeight(height);
    }

    private DockArea areaOf(Screen screen) {
        return DockArea.of(screen.getVisualBounds(), width, baseline);
    }

    /** 包含该点的屏幕；点落在屏幕之外时取最近的一块。 */
    private static Screen screenUnder(double x, double y) {
        Screen nearest = Screen.getPrimary();
        double best = Double.MAX_VALUE;
        for (Screen screen : Screen.getScreens()) {
            Rectangle2D bounds = screen.getBounds();
            double dx = Math.max(0, Math.max(bounds.getMinX() - x, x - bounds.getMaxX()));
            double dy = Math.max(0, Math.max(bounds.getMinY() - y, y - bounds.getMaxY()));
            double distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                nearest = screen;
            }
        }
        return nearest;
    }

    /** 主屏排第一，其余按系统给出的顺序，保证同一台电脑上的序号稳定。 */
    private static List<Screen> orderedScreens() {
        Screen primary = Screen.getPrimary();
        List<Screen> screens = new ArrayList<>();
        screens.add(primary);
        for (Screen screen : Screen.getScreens()) {
            if (!screen.equals(primary)) {
                screens.add(screen);
            }
        }
        return screens;
    }
}
