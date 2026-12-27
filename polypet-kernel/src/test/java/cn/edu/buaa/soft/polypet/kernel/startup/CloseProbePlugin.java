package cn.edu.buaa.soft.polypet.kernel.startup;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.app.AppService;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import javafx.scene.Scene;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;

/** 窗口退出回归测试的外部插件，故意让自己的窗口在撤销时关闭失败。 */
public final class CloseProbePlugin implements Plugin<Void> {
    @Override
    public void apply(Context ctx, Void config) {
        AppService app = ctx.get(AppService.KEY);
        ctx.on(LoaderService.CHANGED, entry -> {
            if (entry.status() == EntryStatus.DISABLED) {
                app.exit();
            }
        });
        ctx.effect(() -> {
            ctx.ui(() -> {
                Stage lingering = new Stage();
                lingering.setScene(new Scene(new Pane(), 160, 80));
                lingering.show();
                Stage second = Window.getWindows().stream().filter(Stage.class::isInstance).map(Stage.class::cast)
                        .filter(stage -> "second".equals(stage.getTitle())).findFirst().orElseThrow();
                second.fireEvent(new WindowEvent(second, WindowEvent.WINDOW_CLOSE_REQUEST));
            });
            return () -> ctx.ui(() -> { throw new IllegalStateException("close-probe-failed"); });
        });
    }
}
