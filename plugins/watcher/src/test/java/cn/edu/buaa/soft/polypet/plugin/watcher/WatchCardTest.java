package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.watcher.WatcherFeed;
import javafx.animation.Animation;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class WatchCardTest {
    @BeforeAll static void startFx() {
        Platform.startup(() -> Platform.setImplicitExit(false));
    }

    @AfterAll static void stopFx() {
        Platform.exit();
    }

    @Test void manualHistorySelectionWinsOverPendingResultTimeout() throws Exception {
        var check = new FutureTask<Void>(() -> {
            var timer = new PauseTransition(javafx.util.Duration.seconds(5));
            var card = new WatchCard(timer);
            try {
                card.download("dl-1", new Download("running.zip", 1, 10, Download.State.ACTIVE));
                card.download("dl-2", new Download("finished.zip", 10, 10, Download.State.COMPLETE));
                var root = Window.getWindows().getFirst().getScene().getRoot();
                root.applyCss();
                root.layout();
                assertEquals(Animation.Status.RUNNING, timer.getStatus());
                var timeout = timer.getOnFinished();
                for (String tab : java.util.List.of("进行中", "历史")) {
                    root.lookupAll(".button").stream().map(Button.class::cast)
                            .filter(b -> b.getText().startsWith(tab)).findFirst().orElseThrow().fire();
                }
                // 已经入队的回调仍可能在停表后到达。
                timeout.handle(new javafx.event.ActionEvent());
                assertTrue(root.lookupAll(".label").stream().map(Label.class::cast)
                        .anyMatch(label -> "finished.zip".equals(label.getText())));
                assertEquals(Animation.Status.STOPPED, timer.getStatus());

                card.download("dl-3", new Download("next.zip", 10, 10, Download.State.COMPLETE));
                timeout.handle(new javafx.event.ActionEvent());
                assertEquals(Animation.Status.RUNNING, timer.getStatus());
                assertTrue(root.lookupAll(".label").stream().map(Label.class::cast)
                        .anyMatch(label -> "next.zip".equals(label.getText())));
                timer.getOnFinished().handle(new javafx.event.ActionEvent());
                assertTrue(root.lookupAll(".label").stream().map(Label.class::cast)
                        .anyMatch(label -> "running.zip".equals(label.getText())));
            } finally {
                card.close();
            }
            return null;
        });
        Platform.runLater(check);
        check.get(15, TimeUnit.SECONDS);
    }

    @Test void fallbackRestoresOnlyOnRequestAndHandsBackToOverlay() throws Exception {
        var check = new FutureTask<Void>(() -> {
            var session = new WatchSession();
            // 直接调用会话入口，测试期间只允许派发 UI 回调，不访问宿主或播放角色动作。
            var ctx = (Context) java.lang.reflect.Proxy.newProxyInstance(Context.class.getClassLoader(),
                    new Class<?>[]{Context.class}, (proxy, method, args) -> {
                        if (!method.getName().equals("ui")) throw new AssertionError(method);
                        ((Runnable) args[0]).run();
                        return null;
                    });
            var pet = (Pet) java.lang.reflect.Proxy.newProxyInstance(Pet.class.getClassLoader(),
                    new Class<?>[]{Pet.class}, (proxy, method, args) -> { throw new AssertionError(method); });
            session.attach("test", pet, ctx, null, null);
            try {
                session.show();
                var fallback = (Stage) Window.getWindows().getFirst();
                var bar = fallback.getScene().lookup(".window-header");
                assertNotNull(bar);
                assertEquals(1, fallback.getScene().getRoot().lookupAll(".window-close").size());
                ((Button) bar.lookup(".window-minimize")).fire();
                assertTrue(fallback.isIconified());
                session.download("dl-live", new Download("demo.zip", 48, 100, Download.State.ACTIVE));
                assertTrue(fallback.isIconified(), "后台进度不应唤起备用窗口");
                session.show();
                assertFalse(fallback.isIconified(), "主动打开应恢复备用窗口");
                assertTrue(fallback.isShowing());
                assertEquals(1, Window.getWindows().size());

                assertSame(bar, fallback.getScene().lookup(".window-header"));
                ((Button) bar.lookup(".window-close")).fire();
                assertFalse(fallback.isShowing());
                assertFalse(session.snapshot().requested());
                session.show();
                var events = new java.util.ArrayList<WatcherFeed.Change>();
                var subscription = session.subscribe(events::add);
                assertFalse(fallback.isShowing());
                assertTrue(session.snapshot().requested());
                assertEquals(.48, session.snapshot().running().getFirst().progress());
                session.show();
                assertEquals(WatcherFeed.Kind.OPEN, events.getFirst().kind());
                assertFalse(fallback.isShowing(), "展示恢复后只由浮层响应");
                subscription.dispose();
            } finally {
                session.close();
            }
            return null;
        });
        Platform.runLater(check);
        check.get(15, TimeUnit.SECONDS);
    }

    private void checkReopen(Stage stage, Runnable open) {
        var minimize = (Button) stage.getScene().lookup(".window-minimize");
        if (minimize != null) minimize.fire();
        else stage.setIconified(true);
        assertTrue(stage.isIconified());
        open.run();
        assertTrue(stage.isShowing());
        assertFalse(stage.isIconified(), stage.getTitle());
    }

    private void snapshot(javafx.scene.Scene scene,String name) throws Exception {
        var image=scene.snapshot(null);
        var result=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),2);
        for(int y=0;y<result.getHeight();y++)
            for(int x=0;x<result.getWidth();x++) result.setRGB(x,y,image.getPixelReader().getArgb(x,y));
        javax.imageio.ImageIO.write(result,"png",new java.io.File("target/"+name+".png"));
    }
    private void checkFollow() {
        var owner=new javafx.stage.Stage(javafx.stage.StageStyle.UNDECORATED);
        var panel=new javafx.stage.Stage(javafx.stage.StageStyle.UNDECORATED);
        var anchor=new javafx.scene.layout.Region();
        owner.setScene(new javafx.scene.Scene(anchor,50,50));
        panel.setScene(new javafx.scene.Scene(new javafx.scene.layout.Region(),100,60));
        boolean[] enabled={true};
        var tracker=WatchBubble.track(panel,anchor,null,()->enabled[0]);
        try {
            owner.setX(200); owner.setY(250);
            owner.show(); panel.show();
            tracker.start();
            double x=panel.getX(),y=panel.getY();
            // 同一轮 FX 事件中连续移动，不给定时器插入重定位的机会。
            for (int i=1;i<=60;i++) {
                owner.setX(200+2*i); owner.setY(250+i);
                assertEquals(x+2*i,panel.getX(),1.1);
                assertEquals(y+i,panel.getY(),1.1);
            }
            double end=panel.getX();
            enabled[0]=false;
            owner.setX(400);
            assertEquals(end,panel.getX());
            tracker.stop();
            enabled[0]=true;
            owner.setX(420);
            assertEquals(end,panel.getX());
            tracker.start();
            assertEquals(x+220,panel.getX(),1.1);
        } finally { tracker.stop(); panel.close(); owner.close(); }
    }

    @org.junit.jupiter.api.io.TempDir java.nio.file.Path dir;
    private WatcherSettings mode(WatcherSettings.Mode mode) {
        return new WatcherSettings(true,true,true,true,true,true,true,true,true,true,true,false,6,true,mode,10);
    }
    @Test void rendersBothSourcesAndReleasesWindow() throws Exception {
        var check = new FutureTask<Void>(() -> {
            checkFollow();
            var card = new WatchCard();
            try {
                int mib = 1024 * 1024;
                card.download("dl-1", new Download("demo.zip",32L * mib,100L * mib,Download.State.ACTIVE));
                card.command("cmd-1",new CommandTask("python",CommandTask.Phase.RUNNING,4,null,"2/10 loss 0.8"));
                card.command("cmd-1",new CommandTask("python",CommandTask.Phase.RUNNING,5,null,"3/10 loss 0.5"));
                var root = Window.getWindows().getFirst().getScene().getRoot();
                root.applyCss();
                root.layout();
                var labels = root.lookupAll(".label").stream().map(n -> ((Label)n).getText()).toList();
                assertTrue(labels.stream().anyMatch(l -> l.contains("demo.zip")));
                assertTrue(labels.stream().anyMatch(l -> l.contains("python")));
                var pin = root.lookupAll(".button").stream().map(Button.class::cast)
                        .filter(b -> "置顶 demo.zip".equals(b.getAccessibleText())).findFirst().orElseThrow();
                card.download("dl-1", new Download("demo.zip",48L * mib,100L * mib,Download.State.ACTIVE));
                assertTrue(root.lookupAll(".button").contains(pin));
                pin.fire();
                assertEquals("已置顶",pin.getText());
                snapshot(root.getScene(),"watch-list");
                var fold = root.lookupAll(".button").stream().map(n -> (Button)n)
                        .filter(b -> b.getText().equals("收起")).findFirst().orElseThrow();
                fold.fire();
                assertEquals("展开",fold.getText());
                card.download("dl-1", new Download("demo.zip",72L * mib,100L * mib,Download.State.ACTIVE));
                card.update(TaskFeed.page("web-oj-123",
                        new PageTask("Accoding · 1133","Judging",PageTask.Status.WATCHING),card.now()));
                assertEquals("展开",fold.getText());
                var focus = root.lookupAll(".label").stream().map(n -> ((Label)n).getText()).toList();
                assertTrue(focus.contains("demo.zip"));
                assertTrue(focus.contains("72%"));
                assertFalse(focus.contains("python"));
                snapshot(root.getScene(),"watch-focus");
                fold.fire();
                card.download("dl-1", new Download("demo.zip",100L * mib,100L * mib,Download.State.COMPLETE));
                assertTrue(root.lookupAll(".label").stream().map(Label.class::cast)
                        .anyMatch(label -> label.getText().contains("下载完成")));
                var store=new SettingsStore();
                store.sync("Edge","11");
                var saved=new java.util.concurrent.atomic.AtomicReference<WatcherSettings>();
                card.configure(store,saved::set);
                card.settings();
                var scene=Window.getWindows().getLast().getScene();
                var panel=scene.getRoot();
                assertNotNull(panel.lookup(".window-minimize"));
                panel.applyCss();
                panel.layout();
                snapshot(scene,"monitor");
                var toggle=(javafx.scene.control.ToggleButton)panel.lookupAll(".toggle-button").stream()
                        .filter(n->"浏览器下载".equals(n.getAccessibleText())).findFirst().orElseThrow();
                toggle.fire();
                checkReopen((Stage) scene.getWindow(), card::settings);
                for (String text : new String[]{"显示","提醒","终端","保存设置"}) {
                    panel.lookupAll(".button").stream().map(Button.class::cast)
                            .filter(b->text.equals(b.getText())).findFirst().orElseThrow().fire();
                    panel.applyCss();
                    panel.layout();
                    if (!text.equals("保存设置")) snapshot(scene,text.equals("显示")?"display":text.equals("终端")?"terminal":"alerts");
                    if (text.equals("提醒")) {
                        panel.lookupAll(".toggle-button").stream().map(javafx.scene.control.ToggleButton.class::cast)
                                .filter(b -> "桌宠动作".equals(b.getAccessibleText())).findFirst().orElseThrow().fire();
                    }
                }
                assertFalse(saved.get().downloads());
                assertFalse(saved.get().reactions());
                card.close();
                var other=new WatchCard();
                store.load(dir);
                try {
                    store.save(mode(WatcherSettings.Mode.ACTION));
                    other.configure(store,x->{});
                    other.command("cmd-2",new CommandTask("python",CommandTask.Phase.SUCCESS,8,0,null));
                    assertTrue(Window.getWindows().isEmpty());
                    store.save(mode(WatcherSettings.Mode.BUBBLE));
                    other.command("cmd-3",new CommandTask("git clone",CommandTask.Phase.RUNNING,1,null,null));
                    assertTrue(Window.getWindows().isEmpty());
                    other.command("cmd-3",new CommandTask("git clone",CommandTask.Phase.SUCCESS,3,0,null));
                    other.command("cmd-4",new CommandTask("npm install",CommandTask.Phase.SUCCESS,6,0,null));
                    assertEquals(1,Window.getWindows().size());
                    var bubble=Window.getWindows().getFirst().getScene();
                    snapshot(bubble,"bubble");
                    bubble.getRoot().lookupAll(".button").stream().map(Button.class::cast)
                            .filter(b -> "查看 2".equals(b.getText())).findFirst().orElseThrow().fire();
                    assertEquals(1,Window.getWindows().size());
                    var view=Window.getWindows().getFirst().getScene();
                    snapshot(view,"bubble-history");
                    assertTrue(view.getRoot().lookupAll(".label").stream().map(Label.class::cast)
                            .anyMatch(l -> "python".equals(l.getText())));
                    try (var monitor=new LocalMonitor(row->{},Platform::runLater,msg->{})) {
                        var picker=new LocalPicker(monitor,()->{});
                        try {
                            picker.open();
                            var pickerScene=Window.getWindows().getLast().getScene();
                            assertNull(pickerScene.lookup(".window-minimize"));
                            assertNotNull(pickerScene.lookup(".window-close"));
                            pickerScene.getRoot().applyCss();
                            var tabs=(javafx.scene.control.TabPane)pickerScene.lookup(".tab-pane");
                            tabs.getSelectionModel().select(1);
                            checkReopen((Stage) pickerScene.getWindow(), picker::open);
                            assertEquals(1, tabs.getSelectionModel().getSelectedIndex());
                            snapshot(pickerScene,"file-picker");
                        } finally { picker.close(); }
                    }
                } finally { other.close(); }
            } finally {
                card.close();
            }
            assertTrue(Window.getWindows().isEmpty());
            return null;
        });
        Platform.runLater(check);
        check.get(15,TimeUnit.SECONDS);
    }
}
