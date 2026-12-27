package cn.edu.buaa.soft.polypet.demo;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.app.AppService;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.stream.Collectors;

/** 观察者模式：通过 loader/changed 更新开发演示的条目状态。 */
public final class DemoControl implements Plugin<Void> {

    private Stage window;
    private Label statuses;
    private Label changeStatus;
    private Button retry;

    /** 通过公开的 loader 和 app 服务操作宿主。 */
    @Override
    public void apply(Context ctx, Void config) {
        LoaderService loader = ctx.get(LoaderService.KEY);
        AppService app = ctx.get(AppService.KEY);
        ctx.on(LoaderService.CHANGED, entry -> ctx.ui(() -> refresh(loader)));
        ctx.effect(() -> {
            ctx.ui(() -> open(ctx, loader, app));
            return () -> ctx.ui(() -> {
                if (window != null) {
                    window.hide();
                    window = null;
                }
            });
        });
    }

    private void open(Context ctx, LoaderService loader, AppService app) {
        window = new Stage();
        window.setTitle("Polypet · 外部 JAR 演示");
        statuses = new Label();
        statuses.setWrapText(true);
        changeStatus = new Label();
        retry = new Button("重试保存");
        retry.setVisible(false);
        retry.managedProperty().bind(retry.visibleProperty());
        var enable = button("启用窗口", ctx, () -> change(ctx, loader, "demo-window", true));
        var disable = button("停用窗口", ctx, () -> change(ctx, loader, "demo-window", false));
        var fail = button("触发故障", ctx, () -> {
            loader.setEnabled("demo-fault", false);
            change(ctx, loader, "demo-fault", true);
        });
        var exit = button("正常退出", ctx, app::exit);
        var content = new VBox(12, new HBox(8, enable, disable, fail, exit), statuses, new HBox(8, changeStatus, retry),
                new Label("数据目录：" + app.homeDir()));
        content.setPadding(new Insets(16));
        window.setScene(new Scene(content, 690, 200));
        window.setOnCloseRequest(event -> {
            event.consume();
            ctx.ui(app::exit);
        });
        refresh(loader);
        window.show();
    }

    private void change(Context ctx, LoaderService loader, String id, boolean enabled) {
        loader.setEnabledAsync(id, enabled).whenComplete((result, error) -> ctx.ui(() -> {
            retry.setVisible(false);
            if (error != null) {
                changeStatus.setText("无法更新 " + id + "，详情见错误日志。");
            } else if (result.saved()) {
                changeStatus.setText(id + " 的配置已保存。");
            } else {
                changeStatus.setText(id + " 的运行状态已更新，保存失败。");
                retry.setOnAction(event -> ctx.ui(() -> change(ctx, loader, id, enabled)));
                retry.setVisible(true);
            }
        }));
    }

    private void refresh(LoaderService loader) {
        if (statuses != null) {
            statuses.setText(loader.entries().stream()
                    .map(entry -> entry.id() + "  " + entry.status() + "  " + entry.failureReason())
                    .collect(Collectors.joining("\n")));
        }
    }

    private static Button button(String label, Context ctx, Runnable action) {
        Button button = new Button(label);
        button.setOnAction(event -> ctx.ui(action));
        return button;
    }
}
