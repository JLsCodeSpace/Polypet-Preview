package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import cn.edu.buaa.soft.polypet.api.service.tray.TrayMenu;
import javafx.scene.control.Alert;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 控制中心插件：在托盘菜单加入「控制中心」，打开后可以按「插件」「设置」两页查看各插件包的状态并启停。
 *
 * <p>本类只负责接线：取服务、登记托盘项和监听器、在卸载时关窗口；界面交给 {@link ControlCenterWindow}。
 * 条目出故障时弹出一句提示，详情在控制中心里看。
 */
public final class PluginCenter implements Plugin<Void> {

    private final Set<Alert> notices = new HashSet<>();

    @Override
    public void apply(Context ctx, Void config) {
        LoaderService loader = ctx.get(LoaderService.KEY);
        ControlCenterWindow window = new ControlCenterWindow(loader, new PackageMemory(ctx::dataDir, ctx.logger()),
                ctx.logger(), new Resources(ctx.logger()), ctx::ui);
        ctx.effect(() -> () -> ctx.ui(() -> {
            for (var notice : List.copyOf(notices)) {
                notice.close();
            }
            window.close();
        }));
        for (var entry : loader.entries()) {
            notifyFailure(ctx, entry);
        }
        ctx.on(LoaderService.CHANGED, entry -> {
            notifyFailure(ctx, entry);
            ctx.ui(window::refresh);
        });
        ctx.track(ctx.get(TrayMenu.KEY).menu().add(new MenuItem("控制中心", () -> ctx.ui(window::show))));
    }

    private void notifyFailure(Context ctx, EntryInfo entry) {
        if (entry.status() != EntryStatus.FAILED) {
            return;
        }
        ctx.ui(() -> {
            var alert = new Alert(Alert.AlertType.WARNING, entry.failureReason());
            alert.setHeaderText(entry.id() + " 出现故障");
            notices.add(alert);
            alert.setOnHidden(event -> notices.remove(alert));
            alert.show();
        });
    }
}
