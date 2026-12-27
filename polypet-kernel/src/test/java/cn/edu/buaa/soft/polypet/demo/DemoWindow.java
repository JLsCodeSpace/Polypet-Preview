package cn.edu.buaa.soft.polypet.demo;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/** 多态与资源封装：用普通 Plugin 契约展示可由内核撤销的窗口。 */
public final class DemoWindow implements Plugin<DemoWindow.Config> {

    private Stage window;

    /** 演示窗口的配置，由宿主从条目的 JSON 绑定。 */
    public record Config(String title) {
        /** 允许省略标题。 */
        public Config {
            if (title == null || title.isBlank()) {
                title = "Polypet JAR 演示";
            }
        }
    }

    /** 创建窗口并将关闭操作绑定到本次启动的 effect。 */
    @Override
    public void apply(Context ctx, Config config) {
        LoaderService loader = ctx.get(LoaderService.KEY);
        ctx.effect(() -> {
            ctx.ui(() -> {
                window = new Stage();
                window.setTitle(config.title());
                window.setScene(new Scene(new StackPane(new Label("此窗口由外部 JAR 创建")), 360, 130));
                window.setOnCloseRequest(event -> {
                    event.consume();
                    ctx.ui(() -> loader.setEnabled(ctx.entryId(), false));
                });
                window.show();
            });
            return () -> ctx.ui(() -> {
                if (window != null) {
                    window.hide();
                    window = null;
                }
            });
        });
    }
}
