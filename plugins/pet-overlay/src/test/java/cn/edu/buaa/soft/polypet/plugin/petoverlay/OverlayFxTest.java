package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.stage.*;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

class OverlayFxTest {
    private final List<Disposable> cleanup = new CopyOnWriteArrayList<>();
    private final List<Throwable> errors = new CopyOnWriteArrayList<>();
    private final List<OverlayState> events = new CopyOnWriteArrayList<>();
    private final AtomicReference<Stage> petStage = new AtomicReference<>(), protectedStage = new AtomicReference<>();
    private final StackPane[] hud = new StackPane[1];
    private final AtomicInteger created = new AtomicInteger();

    @BeforeAll static void startFx() {
        Platform.startup(() -> Platform.setImplicitExit(false));
    }

    @AfterAll static void stopFx() {
        Platform.exit();
    }

    @Test void unchangedFoldButtonStillReportsTheReasonForFolding() throws Exception {
        // 在同一个 FX 任务里完成窗口创建、首次 CSS 测量和三次布局，排除帧间移动的影响。
        var check = new FutureTask<Void>(() -> {
            var owner = stage(200,200,120,130,new StackPane());
            var registry = new OverlayRegistry(() -> {}, fakeContext().logger(), () -> 0);
            var scope = registry.open("test", Runnable::run);
            var card = (OverlayEntry.Card) scope.showCard("big", new CardSpec("大卡片", () -> {
                var root = new StackPane();
                root.setPrefSize(800, 600);
                return new CardSpec.Content(root, null);
            }, 1, true));
            var host = new PopupHost(card, () -> {}, card::expand);
            try {
                host.create();
                var pet = WindowTracker.bounds(owner);
                var area = new Rect(100, 100, 420, 360);
                var layout = new LayoutEngine();
                Runnable arrange = () -> {
                    var item = host.measure(pet, area, false);
                    host.place(owner, pet, layout.plan(pet, area, List.of(), List.of(item)).get(card.id()));
                };
                card.onStateChanged(events::add);
                arrange.run();
                var folded = popup();
                card.collapse();
                arrange.run();
                assertEquals(folded, popup());
                assertEquals(OverlayState.COLLAPSED, card.state());
                card.expand();
                arrange.run();
                arrange.run();
                assertEquals(folded, popup());
                assertEquals(List.of(OverlayState.PENDING, OverlayState.FOLDED,
                        OverlayState.COLLAPSED, OverlayState.FOLDED), events);
            } finally {
                host.close();
                registry.close();
                owner.close();
            }
            return null;
        });
        Platform.runLater(check);
        check.get(15, TimeUnit.SECONDS);
    }

    @Test void realNodesVisibilityAndDisposal() throws Exception {
        Context ctx = fakeContext();
        OverlayService service = new OverlayService(ctx);
        var scope=service.open("sample",Platform::runLater);
        try {
            fx(() -> {
                hud[0]=new StackPane();
                petStage.set(stage(200,200,120,130,hud[0]));
                service.start(fakePet());
                return null;
            });
            var item=scope.showCard("id",new CardSpec("样例",()->{
                created.incrementAndGet();
                var box=new VBox(new Label("可读内容"));
                box.setPrefSize(240,120);
                return new CardSpec.Content(box,null);
            },10,true));
            item.onStateChanged(events::add);
            await(()->events.contains(OverlayState.VISIBLE));
            assertEquals(OverlayState.PENDING,events.getFirst());
            Rect original=fx(this::popup);
            assertEquals(240,original.width(),1);
            // 逐次等待真实窗口坐标变化，防止把“只在最后一次重排”误判为跟随。
            double x0=fx(()->petStage.get().getX());
            for (int step=1;step<=60;step++) {
                double offset=step*2;
                fx(()->{petStage.get().setX(x0+offset);return null;});
                await(()->Math.abs(popup().x()-original.x()-offset)<=1);
            }
            assertEquals(1,events.stream().filter(s->s==OverlayState.VISIBLE).count());
            Rect moved=fx(this::popup);
            fx(()->{
                protectedStage.set(stage(moved.x(),moved.y(),260,150,new StackPane()));
                protectedStage.get().setAlwaysOnTop(true);
                return null;
            });
            await(()->!popup().intersects(WindowTracker.bounds(protectedStage.get()),0));
            item.collapse();
            await(()->item.state()==OverlayState.COLLAPSED && popup().height()<80);
            item.expand();
            await(()->item.state()==OverlayState.VISIBLE);
            fx(()->{petStage.get().hide(); return null;});
            await(()->item.state()==OverlayState.HIDDEN && Window.getWindows().size()==1);
            fx(()->{petStage.get().show(); return null;});
            await(()->item.state()==OverlayState.VISIBLE);
            assertEquals(1,created.get());
            var tracker=new WindowTracker(()->{});
            fx(()->{tracker.start(); assertEquals(2,tracker.size()); tracker.close(); assertEquals(0,tracker.size());return null;});
            item.refresh();
            item.dispose();
            await(()->Window.getWindows().size()==2);
            assertNull(((OverlayEntry)item).value());
            var mounts = new ArrayList<Region>();
            var callbacks = new AtomicInteger();
            for (int i=0;i<4;i++) {
                var card=scope.showCard("id",new CardSpec("多次注册",()->{
                    var root=new StackPane(new Label("内容"));
                    root.setPrefSize(182,72);
                    mounts.add(root);
                    return new CardSpec.Content(root,root);
                },3,true));
                card.onStateChanged(state->{ if (state==OverlayState.VISIBLE) callbacks.incrementAndGet(); });
                await(()->card.state()==OverlayState.VISIBLE);
                fx(()->{mounts.getLast().setPrefWidth(212);card.refresh();return null;});
                await(()->card.state()==OverlayState.VISIBLE && Math.abs(popup().width()-212)<1);
                if (i==3) scope.dispose();
                else card.dispose();
                card.dispose();
                assertNull(((OverlayEntry)card).value());
                await(()->mounts.stream().allMatch(r->r.getParent()==null && r.getScene()==null)
                        && Window.getWindows().size()==2);
            }
            int last=callbacks.get();
            var live=service.open("sample",Platform::runLater);
            var other=live.showStatus("id",new OverlayStatus("继续",-1,null));
            scope.dispose();
            await(()->other.state()==OverlayState.VISIBLE);
            assertEquals(last,callbacks.get());
            live.dispose();
            await(()->Window.getWindows().size()==2);
            assertTrue(errors.isEmpty(),errors.toString());
        } finally {
            service.close();
            fx(()->{
                cleanup.forEach(Disposable::dispose);
                if (petStage.get()!=null) petStage.get().close();
                if (protectedStage.get()!=null) protectedStage.get().close();
                return null;
            });
        }
    }

    private Stage stage(double x,double y,double w,double h,Parent root) {
        var s=new Stage(StageStyle.UNDECORATED);
        s.setScene(new Scene(root,w,h));
        s.setX(x); s.setY(y); s.show();
        return s;
    }

    private Rect popup() {
        return Window.getWindows().stream().filter(w->w instanceof Popup).map(WindowTracker::bounds)
                .filter(Objects::nonNull).findFirst().orElseThrow();
    }

    private Context fakeContext() {
        Logger logger=(Logger)Proxy.newProxyInstance(Logger.class.getClassLoader(),new Class[]{Logger.class},
                (o,m,a)->{if(m.getName().equals("error"))errors.add(new AssertionError(a[0])); return null;});
        return (Context)Proxy.newProxyInstance(Context.class.getClassLoader(),new Class[]{Context.class},(o,m,a)->{
            switch(m.getName()) {
                case "logger": return logger;
                case "entryId": return "manager";
                case "effect": {
                    var resource = ((EffectBody)a[0]).run();
                    cleanup.add(resource);
                    return resource;
                }
                case "ui": Platform.runLater(()->{
                    try { ((Runnable)a[0]).run(); } catch(Throwable t) { errors.add(t); }
                }); return null;
                case "track": cleanup.add((Disposable)a[0]); return a[0];
                default: throw new UnsupportedOperationException(m.getName());
            }
        });
    }

    private Pet fakePet() {
        Slot<Node> slot=node->{hud[0].getChildren().add(node);return ()->hud[0].getChildren().remove(node);};
        Slot<MenuItem> menu=item->()->{};
        return (Pet)Proxy.newProxyInstance(Pet.class.getClassLoader(),new Class[]{Pet.class},
                (o,m,a)-> m.getName().equals("hud") ? slot : menu);
    }

    private <T> T fx(Callable<T> task) throws Exception {
        var future=new FutureTask<>(task);
        Platform.runLater(future);
        return future.get(5,TimeUnit.SECONDS);
    }

    private void await(BooleanSupplier condition) throws Exception {
        for (int i=0;i<150;i++) {
            if (fx(condition::getAsBoolean)) return;
            Thread.sleep(25);
        }
        fail("等待界面变化超时 "+events+" "+errors);
    }
}
