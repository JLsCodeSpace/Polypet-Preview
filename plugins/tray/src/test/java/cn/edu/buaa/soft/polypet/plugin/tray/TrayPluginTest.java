package cn.edu.buaa.soft.polypet.plugin.tray;

import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.service.app.AppService;
import cn.edu.buaa.soft.polypet.api.service.tray.TrayMenu;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 用假的图标安装方式检查组装；真实托盘图标和弹出菜单需要手动验收。 */
class TrayPluginTest {

    private final CountingApp app = new CountingApp();
    private final FakeContext ctx = new FakeContext().with(AppService.KEY, app);
    private TrayIconHost.MenuRequest clicks;
    private int iconsRemoved;

    private final TrayPlugin plugin = new TrayPlugin(onMenuRequest -> {
        clicks = onMenuRequest;
        return () -> iconsRemoved++;
    });

    @Test
    void providesTheMenuWithExitLast() throws Exception {
        plugin.apply(ctx, null);
        TrayMenu tray = assertInstanceOf(TrayMenu.class, ctx.provided.get(TrayMenu.KEY));
        MenuItem center = new MenuItem("插件中心", () -> { });
        tray.menu().add(center);

        List<MenuItem> items = ((OrderedSlot<MenuItem>) tray.menu()).items();

        assertEquals(List.of("插件中心", "退出"), items.stream().map(MenuItem::label).toList());
        assertEquals(MenuItem.ORDER_LAST, items.getLast().order());
    }

    @Test
    void exitAsksTheAppToExitOnTheUiThread() throws Exception {
        plugin.apply(ctx, null);
        MenuItem exit = ((OrderedSlot<MenuItem>) ((TrayMenu) ctx.provided.get(TrayMenu.KEY)).menu()).items().getLast();
        ctx.runUi();

        exit.action().run();
        assertEquals(0, app.exits);
        ctx.runUi();

        assertEquals(1, app.exits);
    }

    @Test
    void clickingTheIconQueuesThePopupOnTheUiThread() throws Exception {
        plugin.apply(ctx, null);
        int queued = ctx.uiQueue.size();

        clicks.at(1800, 1050);

        assertEquals(queued + 1, ctx.uiQueue.size());
    }

    @Test
    void unloadRemovesTheIconAndWithdrawsTheMenu() throws Exception {
        plugin.apply(ctx, null);

        ctx.close();

        assertEquals(1, iconsRemoved);
        assertTrue(ctx.provided.isEmpty());
    }

    @Test
    void missingSystemTrayFailsApplyWithItsReason() {
        TrayPlugin noTray = new TrayPlugin(onMenuRequest -> {
            throw new IllegalStateException("当前系统不支持托盘图标");
        });

        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> noTray.apply(ctx, null));

        assertEquals("当前系统不支持托盘图标", failure.getMessage());
        assertTrue(ctx.provided.isEmpty());
    }

    /** 只数退出请求的应用服务。 */
    private static final class CountingApp implements AppService {
        private int exits;

        @Override
        public void exit() {
            exits++;
        }

        @Override
        public Path homeDir() {
            return Path.of(".");
        }
    }
}
