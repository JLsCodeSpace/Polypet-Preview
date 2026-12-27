package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.watcher.WatcherFeed;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import javafx.scene.Scene;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.stage.Stage;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** 一次监看会话。采样、测速、历史和动作与展示订阅的生命周期分离。 */
final class WatchSession implements WatcherFeed {
    private final TaskManager manager = new TaskManager();
    private final ProgressGuard guard = new ProgressGuard();
    private final AtomicReference<Consumer<Change>> subscriber = new AtomicReference<>();
    private SettingsStore store = new SettingsStore();
    private Consumer<WatcherSettings> commit;
    private ResultFeedback feedback;
    private BrowserLinks links;
    private LocalMonitor local;
    private Context context;
    private String key;
    private LocalPicker picker;
    private WatcherSettingsPane pane;
    private boolean requested;
    private volatile boolean stopped;
    private WatchPanel fallback;
    private Stage stage;

    void attach(String key, Pet pet, Context ctx, BrowserLinks links, LocalMonitor local) {
        this.key=key;
        this.local=local;
        this.links=links;
        context=ctx;
        feedback=new ResultFeedback(pet);
    }

    void configure(SettingsStore settings, Consumer<WatcherSettings> writer) {
        store=settings;
        commit=writer;
    }

    long now() { return System.nanoTime()/1_000_000; }

    @Override public boolean copyKey() {
        if (key==null || stopped) return false;
        var clip=new ClipboardContent();
        clip.putString(key);
        return Clipboard.getSystemClipboard().setContent(clip);
    }

    @Override public void settings() {
        if (stopped) return;
        if (pane == null || !pane.visible()) pane = new WatcherSettingsPane(store.get(), commit,
                reaction -> feedback == null ? "等待桌宠连接" : feedback.preview(reaction));
        pane.open(this::copyKey,store);
    }

    void saved(boolean ok) {
        if (pane!=null) pane.saved(ok);
        if (!ok) return;
        manager.filter(store.get());
        guard.reset();
        if (store.get().mode()!=WatcherSettings.Mode.PANEL) requested=false;
        emit(new Change(Kind.SETTINGS,null,null));
    }

    @Override public void create() {
        if (stopped || local==null) return;
        if (picker==null) picker=new LocalPicker(local,()->{
            if (store.get().mode()==WatcherSettings.Mode.PANEL) show();
        });
        picker.open();
    }

    void command(String id, CommandTask task) {
        if (!store.get().commands()) return;
        manager.sample(id,task.metric());
        update(TaskFeed.command(id,task,now()),task.phase()+"/"+task.metric());
    }

    void download(String id, Download task) {
        if (store.get().downloads()) update(manager.download(id,task,now()),task.received());
    }

    void update(TaskManager.Row row) {
        update(row,row.source().equals("评测") ? row.detail() : null);
    }

    private void update(TaskManager.Row row,Object marker) {
        var s=store.get();
        if (stopped || !s.allow(row.id(),row.name())) return;
        if (s.stallSeconds()>0) guard.observe(row,marker);
        if (manager.put(row)) announce(row);
        emit(new Change(Kind.UPDATE,null,null));
    }

    private void announce(TaskManager.Row row) {
        var settings=store.get();
        if (!settings.notifyFor(row.state()) || row.state()==TaskManager.State.STOPPED) return;
        if (feedback!=null) feedback.result(row,settings);
        if (settings.mode()==WatcherSettings.Mode.ACTION) return;
        if (settings.mode()==WatcherSettings.Mode.PANEL) requested=true;
        emit(new Change(Kind.ANNOUNCE,task(row),null));
    }

    void checkTimeout() {
        if (links!=null) links.expire(System.nanoTime());
        if (pane!=null) pane.refresh(store);
        boolean changed=manager.expire(now(),this::announce);
        changed |= guard.check(manager.list(true),now(),store.get().stallSeconds(),this::announce);
        if (changed) emit(new Change(Kind.UPDATE,null,null));
    }

    private TaskAction action(TaskManager.Row row) {
        if (row.local() && row.active() && local!=null)
            return new TaskAction("停止监看",()->local.stop(row.id()));
        if (local!=null && row.id().startsWith("file-") && row.state()==TaskManager.State.SUCCESS)
            return new TaskAction("打开目录",()->local.reveal(row.id(),this::status));
        if (links==null || !links.known(row.id())) return null;
        String label=row.id().startsWith("dl-") ? "定位文件" : "返回网页";
        return new TaskAction(label,()->links.open(row.id(),text->context.ui(()->status(text))));
    }

    private void status(String text) { emit(new Change(Kind.MESSAGE,null,text)); }

    private Task task(TaskManager.Row row) {
        var op=action(row);
        return new Task(row.id(),row.name(),row.detail(),row.progress(),row.state().name(),row.seen(),
                manager.curve(row.id()),manager.pinned(row.id()),op==null ? null : op.label());
    }

    @Override public Snapshot snapshot() {
        var s=store.get();
        return new Snapshot(manager.list(true).stream().map(guard::display).map(this::task).toList(),
                manager.list(false).stream().map(this::task).toList(),s.follow(),s.fold(),s.hide(),s.delay(),
                s.mode()==WatcherSettings.Mode.PANEL,s.mode()==WatcherSettings.Mode.BUBBLE,requested);
    }

    @Override public void requested(boolean show) { requested=show; }
    @Override public void pin(String id) { manager.togglePin(id); }
    @Override public void clearHistory() {
        manager.clearHistory();
        if (local!=null) local.clearHistory();
    }

    @Override public void act(String id) {
        if (stopped) return;
        for (boolean active : new boolean[]{true,false}) {
            for (var row : manager.list(active)) {
                if (row.id().equals(id)) {
                    TaskAction op=action(row);
                    if (op!=null) op.run().run();
                    return;
                }
            }
        }
    }

    @Override public Disposable subscribe(Consumer<Change> consumer) {
        if (stopped) return ()->{};
        if (!subscriber.compareAndSet(null,Objects.requireNonNull(consumer)))
            throw new IllegalStateException("已有监看展示条目");
        if (stage!=null && stage.isShowing()) {
            stage.hide();
            requested=true;
        }
        return ()->subscriber.compareAndSet(consumer,null);
    }

    private void emit(Change change) {
        Consumer<Change> view=subscriber.get();
        if (view!=null) {
            try {
                view.accept(change);
            } catch (RuntimeException | LinkageError failure) {
                // 不能让显示端的异常记到持有 HTTP 服务的业务条目名下。
                subscriber.compareAndSet(view,null);
                if (context!=null) context.logger().error("监看提示不可用，可从菜单查看任务",null);
            }
        }
        if (stage!=null && stage.isShowing()) fallback.render();
    }

    /** 展示服务离线时只响应主动菜单，普通窗口沿用同一个列表视图。 */
    void show() {
        if (stopped) return;
        requested=true;
        if (subscriber.get()!=null) {
            emit(new Change(Kind.OPEN,null,null));
            return;
        }
        if (stage==null) {
            stage=new Stage();
            stage.setTitle("帮我盯一下 · 任务管理");
            stage.setMinWidth(434);
            stage.setMinHeight(246);
            fallback = new WatchPanel(this, context::ui);
            WindowFrame.install(stage, new Scene(fallback.window(), 450, 494));
            stage.setOnHidden(e->requested=false);
        }
        fallback.open();
        stage.show();
        // 最小化时窗口仍处于 showing 状态。仅在用户主动打开时还原，后台刷新不抢焦点。
        stage.setIconified(false);
        stage.toFront();
    }

    void stop() {
        stopped=true;
        subscriber.set(null);
    }

    void close() {
        stop();
        if (stage!=null) stage.close();
        if (picker!=null) picker.close();
        if (pane!=null) pane.close();
    }
}
