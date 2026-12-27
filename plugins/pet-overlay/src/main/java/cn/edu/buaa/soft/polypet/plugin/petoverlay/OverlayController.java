package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import javafx.animation.AnimationTimer;
import java.time.Duration;
import java.util.*;

/** JavaFX 线程的展示协调器。只在输入变化时等待下一帧，不持续扫描窗口。 */
final class OverlayController {
    private final Context ctx;
    private final OverlayRegistry registry;
    private final WindowTracker tracker;
    private final Runnable request;
    private final PetAnchor anchor;
    private final LayoutEngine layout = new LayoutEngine();
    private final Map<OverlayEntry,PopupHost> hosts = new LinkedHashMap<>();
    private Disposable timer = () -> {};
    private OverlayEntry selected;
    private Slot<MenuItem> menu;
    private Disposable restoreMenu;
    private boolean closed;
    private final AnimationTimer pulse = new AnimationTimer() {
        @Override public void handle(long now) {
            stop();
            if (!closed) ctx.ui(OverlayController.this::arrange);
        }
    };

    OverlayController(Context ctx, OverlayRegistry registry, WindowTracker tracker, Runnable request) {
        this.ctx=ctx;
        this.registry=registry;
        this.tracker=tracker;
        this.request=request;
        anchor=new PetAnchor(request);
    }

    void start(Pet pet) {
        tracker.start();
        ctx.track(pet.hud().add(anchor.node()));
        menu = pet.menu();
        request();
    }

    private List<OverlayEntry> waiting() {
        return registry.snapshot().stream().filter(e -> e instanceof OverlayEntry.Card && !e.hidden()
                && e.state()!=OverlayState.VISIBLE && e.state()!=OverlayState.HIDDEN).toList();
    }

    private void updateMenu() {
        boolean needed = !waiting().isEmpty();
        if (needed && restoreMenu == null) {
            restoreMenu = ctx.effect(() -> menu.add(new MenuItem("展开桌宠卡片",52,()->ctx.ui(this::restore))));
        } else if (!needed && restoreMenu != null) {
            restoreMenu.dispose();
            restoreMenu = null;
        }
    }

    private void restore() {
        var cards = waiting();
        if (cards.isEmpty()) return;
        promote(cards.get((cards.indexOf(selected)+1)%cards.size()));
    }

    private void promote(OverlayEntry entry) {
        selected = entry;
        ((CardHandle)selected).expand();
    }

    void request() { if (!closed) pulse.start(); }

    private void arrange() {
        if (closed) return;
        timer.dispose();
        registry.tick(hovered());
        var active = registry.snapshot();
        if (selected!=null && !active.contains(selected)) selected=null;
        for (var entry : List.copyOf(hosts.keySet())) {
            if (!active.contains(entry)) closeHost(entry);
        }
        var owner=anchor.owner();
        var pet=WindowTracker.bounds(owner);
        var area=pet==null ? null : anchor.area(pet);
        var obstacles = tracker.reserved(owner, pet != null && active.stream().anyMatch(e -> !e.hidden()));
        var next=registry.nextNotice();
        var requests=new ArrayList<LayoutEngine.Item>();
        for (var e : active) {
            try {
                if (e.state()==OverlayState.DISPOSED) continue;
                if (pet==null || e.hidden()) {
                    suspend(e, OverlayState.HIDDEN);
                } else if (e.value() instanceof Notice && e!=next) {
                    suspend(e, OverlayState.PENDING);
                } else {
                    var host = hosts.get(e);
                    if (host==null) {
                        host = new PopupHost(e,request,() -> promote(e));
                        hosts.put(e,host);
                        host.create();
                    }
                    var item = host.measure(pet, area, selected==e);
                    if (item!=null) requests.add(item);
                }
            } catch (RuntimeException | LinkageError ex) { failed(e,ex); }
        }
        if (pet!=null) {
            var plan=layout.plan(pet,area,obstacles,requests);
            for (var e : active) {
                var p = plan.get(e.id());
                if (p==null || e.state()==OverlayState.DISPOSED) continue;
                try {
                    if (hosts.get(e).place(owner,pet,p)) request();
                } catch (RuntimeException | LinkageError ex) { failed(e,ex); }
            }
        }
        updateMenu();
        long delay=registry.tick(hovered());
        if (delay!=Long.MAX_VALUE) timer=ctx.setTimeout(Duration.ofMillis(delay),request);
    }

    private OverlayEntry hovered() {
        for (var host : hosts.entrySet()) {
            if (host.getKey().value() instanceof Notice && host.getValue().hovered()) return host.getKey();
        }
        return null;
    }

    private void suspend(OverlayEntry e, OverlayState reason) {
        var host = hosts.get(e);
        if (host!=null) host.hide(reason);
        else e.transition(reason);
    }

    private void failed(OverlayEntry e, Throwable failure) {
        registry.failed("展示",e,failure);
        closeHost(e);
    }

    private void closeHost(OverlayEntry e) {
        PopupHost host = hosts.remove(e);
        if (host==null) return;
        try { host.close(); }
        catch (RuntimeException failure) { ctx.logger().error("清理浮层失败",failure); }
    }

    void close() {
        closed=true;
        pulse.stop();
        timer.dispose();
        if (restoreMenu != null) restoreMenu.dispose();
        tracker.close();
        anchor.close();
        List.copyOf(hosts.keySet()).forEach(this::closeHost);
        selected=null;
    }
}
