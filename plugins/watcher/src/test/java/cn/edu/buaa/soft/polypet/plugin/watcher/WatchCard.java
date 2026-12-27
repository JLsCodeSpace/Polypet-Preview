package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import java.util.function.Consumer;

/** 给原有独立 JavaFX 场景测试装配真实 WatchSession 和 WatchPresentation，窗口只作同步测试容器。 */
final class WatchCard implements OverlayScope {
    private final WatchSession session=new WatchSession();
    private final WatchPresentation view;
    private final Disposable subscription;
    private WindowHandle bubble;

    WatchCard() {
        this(new javafx.animation.PauseTransition(javafx.util.Duration.seconds(5)));
    }

    WatchCard(javafx.animation.PauseTransition result) {
        view = new WatchPresentation(session, this, Runnable::run, result);
        subscription = session.subscribe(view::accept);
    }

    void download(String id,Download d) { session.download(id,d); }
    void command(String id,CommandTask task) { session.command(id,task); }
    void update(TaskManager.Row row) { session.update(row); }
    void configure(SettingsStore store,Consumer<WatcherSettings> writer) { session.configure(store,writer); }
    void settings() { session.settings(); }
    long now() { return session.now(); }
    void close() { dispose(); }

    @Override public void dispose() {
        subscription.dispose();
        view.close();
        session.close();
    }

    @Override public CardHandle showCard(String id,CardSpec spec) {
        var content=spec.factory().get();
        var window=new WindowHandle();
        window.stage.setScene(new Scene(new VBox(content.root()),368,425));
        return window;
    }

    @Override public OverlayHandle showNotice(String id,Notice notice) {
        if (bubble!=null) bubble.dispose();
        bubble=new WindowHandle();
        var body=new VBox(new Label(notice.title()),new Label(notice.body()));
        for (var a : notice.actions()) {
            var b=new Button(a.label());
            b.setOnAction(e->a.run().run());
            body.getChildren().add(b);
        }
        bubble.stage.setScene(new Scene(body,328,110));
        bubble.show();
        return bubble;
    }

    @Override public StatusHandle showStatus(String key,OverlayStatus s) { throw new AssertionError(); }

    private static final class WindowHandle implements CardHandle {
        private final Stage stage=new Stage();
        private OverlayState state=OverlayState.PENDING;
        private Consumer<OverlayState> change=ignored->{};
        private boolean follow=true;

        @Override public OverlayState state() { return state; }
        @Override public Disposable onStateChanged(Consumer<OverlayState> handler) {
            change=handler;
            return ()->change=ignored->{};
        }
        @Override public void collapse() { hide(); }
        @Override public void expand() { show(); }
        @Override public void pin() { follow=false; }
        @Override public void follow() { follow=true; }
        @Override public boolean following() { return follow; }
        @Override public void refresh() { stage.sizeToScene(); }
        @Override public void hide() { stage.hide(); change.accept(state=OverlayState.HIDDEN); }
        @Override public void show() { stage.show(); change.accept(state=OverlayState.VISIBLE); }
        @Override public void dispose() { stage.close(); state=OverlayState.DISPOSED; }
    }
}
