package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.service.loader.EnableResult;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/**
 * 控制中心窗口：无边框圆角窗口，左侧栏（LOGO 和「插件」「设置」导航），右侧内容区（首页、列表页或详情页，加右上角关闭按钮）。
 *
 * <p>窗口第一次打开时才创建，关闭只是隐藏，下次打开复用同一个窗口并回到首页。拖动侧栏移动窗口。
 * 内容区不保存插件状态，每次渲染都向 {@link LoaderService} 取最新快照，收到状态变化时调用 {@link #refresh()} 重建当前页。
 * 启停失败或配置没能保存时，在内容区底部显示几秒提示。所有方法都必须在 JavaFX 线程调用。
 */
final class ControlCenterWindow {

    static final double WIDTH = 960;
    static final double HEIGHT = 640;
    private static final double SIDEBAR_WIDTH = 200;

    private static final Duration NOTICE_TIME = Duration.seconds(5);

    private final LoaderService loader;
    private final PackageSwitcher switcher;
    private final Logger log;
    private final Consumer<Runnable> ui;
    private final Resources resources;
    private final Map<Section, NavButton> navButtons = new EnumMap<>(Section.class);
    private final StackPane content = new StackPane();
    private final Label notice = new Label();
    private final PauseTransition noticeTimer = new PauseTransition(NOTICE_TIME);
    private Stage stage;
    private Section section;
    private String detailPackage;
    private double dragX;
    private double dragY;

    /**
     * @param memory 各包关闭前开着的条目，整体开关据此恢复
     * @param ui     把任务转到 JavaFX 线程，启停结果在内核线程上返回，要经它回到界面
     */
    ControlCenterWindow(LoaderService loader, PackageMemory memory, Logger log, Resources resources,
                        Consumer<Runnable> ui) {
        this.loader = loader;
        this.switcher = new PackageSwitcher(memory, this::setEntryEnabled);
        this.log = log;
        this.resources = resources;
        this.ui = ui;
        notice.getStyleClass().add("notice");
        notice.setWrapText(true);
        StackPane.setAlignment(notice, Pos.BOTTOM_CENTER);
        noticeTimer.setOnFinished(event -> {
            notice.setText("");
            render();
        });
    }

    /** 打开窗口并置于最前；原本隐藏着的，先回到首页。 */
    void show() {
        if (stage == null) {
            stage = createStage();
        }
        if (!stage.isShowing()) {
            navigate(null, null);
            stage.show();
            stage.centerOnScreen();
        }
        stage.setIconified(false);
        stage.toFront();
        stage.requestFocus();
    }

    /** 窗口显示着时，按最新快照重建当前页。 */
    void refresh() {
        if (stage != null && stage.isShowing()) {
            render();
        }
    }

    /** 插件卸载时彻底关闭窗口。 */
    void close() {
        if (stage != null) {
            stage.close();
        }
    }

    private Stage createStage() {
        HBox root = new HBox(sidebar(), content);
        root.getStyleClass().add("control-center");
        content.getStyleClass().add("content");
        HBox.setHgrow(content, Priority.ALWAYS);
        Rectangle clip = new Rectangle(WIDTH, HEIGHT);
        clip.setArcWidth(16);
        clip.setArcHeight(16);
        root.setClip(clip);

        Scene scene = new Scene(root, WIDTH, HEIGHT, Color.TRANSPARENT);
        resources.stylesheet("control-center.css").ifPresent(scene.getStylesheets()::add);
        Stage created = new Stage(StageStyle.TRANSPARENT);
        created.setTitle("Polypet · 控制中心");
        resources.image("polypet-icon.png").ifPresent(created.getIcons()::add);
        created.setScene(scene);
        return created;
    }

    private Node sidebar() {
        VBox nav = new VBox(4);
        for (Section each : Section.values()) {
            NavButton button = new NavButton(each, resources.text(each.icon()), () -> navigate(each, null));
            navButtons.put(each, button);
            nav.getChildren().add(button.node());
        }
        VBox sidebar = new VBox(32, logo(176, 45.913), nav);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setMinWidth(SIDEBAR_WIDTH);
        sidebar.setMaxWidth(SIDEBAR_WIDTH);
        sidebar.setOnMousePressed(event -> {
            dragX = stage.getX() - event.getScreenX();
            dragY = stage.getY() - event.getScreenY();
        });
        sidebar.setOnMouseDragged(event -> {
            stage.setX(event.getScreenX() + dragX);
            stage.setY(event.getScreenY() + dragY);
        });
        return sidebar;
    }

    /** 横版 LOGO，拉伸到给定大小；图片读不到时留出同样大小的空位。 */
    private Node logo(double width, double height) {
        ImageView view = new ImageView();
        resources.image("polypet-logo.png").ifPresent(view::setImage);
        view.setFitWidth(width);
        view.setFitHeight(height);
        view.setSmooth(true);
        StackPane box = new StackPane(view);
        box.setMinSize(width, height);
        box.setMaxSize(width, height);
        return box;
    }

    /** 切换页面：{@code target} 为 {@code null} 是首页，{@code packageId} 为 {@code null} 是列表页。 */
    private void navigate(Section target, String packageId) {
        section = target;
        detailPackage = packageId;
        navButtons.forEach((each, button) -> button.setSelected(each == target));
        render();
    }

    private void render() {
        content.getChildren().setAll(page(), CloseButton.create(stage::hide));
        if (!notice.getText().isEmpty()) {
            content.getChildren().add(notice);
        }
    }

    private void showNotice(String text) {
        notice.setText(text);
        noticeTimer.playFromStart();
        render();
    }

    private Node page() {
        if (section == null) {
            Node logo = logo(352, 92);
            logo.getStyleClass().add("home-logo");
            return logo;
        }
        Catalog catalog = new Catalog(loader.packages(), loader.entries());
        if (detailPackage != null) {
            var summary = catalog.find(detailPackage);
            if (summary.isPresent()) {
                return PackageDetailView.create(section, summary.get(), () -> navigate(section, null),
                        switcher::switchPackage, (entry, enabled) -> switcher.switchEntry(summary.get(), entry, enabled));
            }
            detailPackage = null;
        }
        return PackageListView.create(section, catalog.in(section.category()),
                summary -> navigate(section, summary.id()), switcher::switchPackage);
    }

    private void setEntryEnabled(EntryInfo entry, boolean enabled, Runnable finished) {
        String action = enabled ? "启用" : "停用";
        try {
            loader.setEnabledAsync(entry.id(), enabled).whenComplete((result, failure) -> ui.accept(() -> {
                finished.run();
                report(entry.id(), action, result, failure);
            }));
        } catch (IllegalArgumentException | IllegalStateException refused) {
            finished.run();
            log.warn("无法" + action + " " + entry.id() + "：" + refused.getMessage());
            showNotice("无法" + action + " " + entry.id() + "：" + refused.getMessage());
        }
    }

    /** 启停请求完成后：失败或没保存就提示一句；无论结果如何都重建一次，让忙状态的开关恢复。 */
    private void report(String entryId, String action, EnableResult result, Throwable failure) {
        Throwable cause = failure instanceof CompletionException wrapped && wrapped.getCause() != null
                ? wrapped.getCause() : failure;
        if (cause instanceof UnsupportedOperationException) {
            refresh();
        } else if (cause != null) {
            log.warn(action + " " + entryId + " 失败", cause);
            showNotice(action + " " + entryId + " 失败，请稍后再试。详情见 error.log");
        } else if (!result.saved()) {
            showNotice("已" + action + " " + entryId + "，但配置没能保存，重启后会恢复原状");
        } else {
            refresh();
        }
    }
}
