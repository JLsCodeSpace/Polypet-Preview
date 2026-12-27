package cn.edu.buaa.soft.polypet.kernel.startup;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.kernel.config.ConfigStore;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/** 继承 JavaFX 的 Application 接入启动回调，系统提示由启动层负责，桌宠窗口由插件创建。 */
public final class PolypetApplication extends Application {

    /** 启动 JavaFX 平台。 */
    public static void main(String[] args) {
        launch(args);
    }

    /** 启动宿主。文件扫描和内核初始化在后台进行。 */
    @Override
    public void start(Stage ignored) {
        Platform.setImplicitExit(false);
        boolean demo = getParameters().getRaw().contains("--demo");
        Thread.ofPlatform().name("polypet-start").start(() -> startHost(demo));
    }

    private static void startHost(boolean demo) {
        AppPaths paths;
        try {
            AppPaths selected = AppPaths.resolve();
            paths = demo && System.getProperty("polypet.home", "").isBlank()
                    ? new AppPaths(selected.homeDir().resolve("demo")) : selected;
        } catch (RuntimeException error) {
            System.err.println("无法定位数据目录：" + error.getMessage());
            Platform.runLater(() -> showErrorAndExit("无法定位 Polypet 的数据目录。"));
            return;
        }
        ConfigStore store = demo ? new ConfigStore(paths, "demo-polypet.json") : new ConfigStore(paths);
        KernelLog logs = new KernelLog(paths);
        installExceptionHandler(logs.forKernel());
        try {
            var host = KernelHost.start(paths, store, logs, Platform::runLater,
                    message -> Platform.runLater(() -> show(Alert.AlertType.WARNING, message)),
                    diagnostic -> Platform.runLater(() ->
                            diagnostic.ifPresentOrElse(PolypetApplication::showErrorAndExit, Platform::exit)));
            if (host.isEmpty()) {
                Platform.runLater(() -> showErrorAndExit("Polypet 已在此数据目录中运行。"));
            }
        } catch (IOException | RuntimeException error) {
            logs.forKernel().error("启动 Polypet 失败", error);
            Platform.runLater(() -> showErrorAndExit("Polypet 无法启动：" + error.getMessage()));
        }
    }

    private static void installExceptionHandler(Logger log) {
        AtomicBoolean alertOpen = new AtomicBoolean();
        Thread.UncaughtExceptionHandler handler = (thread, error) -> {
            log.error("线程发生未处理异常：" + thread.getName(), error);
            if (alertOpen.compareAndSet(false, true)) {
                Platform.runLater(() -> {
                    try {
                        show(Alert.AlertType.ERROR, "Polypet 遇到意外错误，详情见 logs/error.log。")
                                .setOnHidden(event -> alertOpen.set(false));
                    } catch (RuntimeException failure) {
                        alertOpen.set(false);
                        log.error("显示错误提示失败", failure);
                    }
                });
            }
        };
        Thread.setDefaultUncaughtExceptionHandler(handler);
        Platform.runLater(() -> Thread.currentThread().setUncaughtExceptionHandler(handler));
    }

    private static void showErrorAndExit(String message) {
        try {
            show(Alert.AlertType.ERROR, message).setOnHidden(event -> Platform.exit());
        } catch (RuntimeException failure) {
            System.err.println(message);
            Platform.exit();
        }
    }

    private static Alert show(Alert.AlertType type, String message) {
        Alert alert = new Alert(type);
        alert.setTitle("Polypet");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.show();
        return alert;
    }
}
