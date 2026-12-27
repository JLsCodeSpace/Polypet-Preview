package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import cn.edu.buaa.soft.polypet.api.service.watcher.WatcherFeed;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import java.util.*;
import java.util.function.Consumer;

/** 订阅当前任务，按提醒模式更新面板或气泡。超时从真正可见开始。 */
final class WatchPresentation {
    private final WatcherFeed feed;
    private final OverlayScope scope;
    private final Consumer<Runnable> ui;
    private final PauseTransition fold = new PauseTransition();
    private final PauseTransition message = new PauseTransition(Duration.seconds(3.5));
    private final PauseTransition result;
    private WatchPanel panel;
    private CardHandle handle;
    private OverlayHandle bubble;
    private int count;
    private long resultVersion;
    private boolean showing, temporary;

    WatchPresentation(WatcherFeed feed, OverlayScope scope, Consumer<Runnable> ui) {
        this(feed, scope, ui, new PauseTransition(Duration.seconds(5)));
    }

    WatchPresentation(WatcherFeed feed, OverlayScope scope, Consumer<Runnable> ui, PauseTransition result) {
        this.feed=feed;
        this.scope=scope;
        this.ui=ui;
        this.result=result;
        fold.setOnFinished(e -> ui.accept(this::fold));
        message.setOnFinished(e -> ui.accept(()->panel.message(null)));
    }

    void accept(WatcherFeed.Change change) {
        var s=feed.snapshot();
        switch (change.kind()) {
            case OPEN -> open();
            case SETTINGS -> {
                clearBubble();
                if (!s.panel()) hide();
                if (handle!=null) {
                    if (s.follow()) handle.follow(); else handle.pin();
                    panel.render();
                    restart();
                }
            }
            case MESSAGE -> {
                if (!showing && !"已定位来源".equals(change.message())) open();
                if (showing) { panel.message(change.message()); message.playFromStart(); }
            }
            case ANNOUNCE -> {
                var row=change.task();
                boolean running=Set.of("LIVE","PAUSED").contains(row.state());
                if (s.bubble() && !running) notify(row,s.delay());
                if (s.panel()) {
                    ensurePanel();
                    if (!running || !temporary) {
                        cancelResult();
                        temporary=!running && !row.state().equals("STALLED");
                        panel.announce(!temporary);
                    }
                    display();
                }
            }
            case UPDATE -> {
                if (showing) {
                    panel.render();
                    if (s.running().isEmpty() && fold.getStatus()!=javafx.animation.Animation.Status.RUNNING) restart();
                }
            }
        }
    }

    private void ensurePanel() {
        if (panel!=null) return;
        panel=new WatchPanel(feed,this::hide,ui);
        panel.root().setOnMouseEntered(e->{fold.stop();panel.followLabel();});
        panel.root().setOnMouseExited(e->restart());
        panel.grip().setOnMouseReleased(e->panel.followLabel());
        handle=scope.showCard("tasks",new CardSpec("帮我盯一下",
                ()->new CardSpec.Content(panel.root(),panel.grip()),70,feed.snapshot().follow()));
        panel.bind(handle, this::cancelResult);
        handle.onStateChanged(state->{
            if (state==OverlayState.VISIBLE) restart();
            else { fold.stop(); stopResultTimer(); }
        });
    }

    void open() {
        clearBubble();
        ensurePanel();
        cancelResult();
        panel.open();
        display();
    }

    private void display() {
        showing=true;
        feed.requested(true);
        handle.expand();
        restart();
    }

    private void stopResultTimer() {
        resultVersion++;
        result.stop();
    }

    private void cancelResult() {
        temporary=false;
        stopResultTimer();
    }

    private void restart() {
        if (!showing || handle.state()!=OverlayState.VISIBLE) return;
        if (temporary) {
            long version = ++resultVersion;
            result.setOnFinished(e -> ui.accept(() -> {
                // 用户切页或后续任务重启计时后，旧回调即使已排进界面队列也不能改页。
                if (version != resultVersion || !temporary) return;
                temporary=false;
                if (showing && !feed.snapshot().running().isEmpty()) panel.select(true);
            }));
            result.playFromStart();
        }
        fold.setDuration(Duration.seconds(feed.snapshot().delay()));
        if (!panel.root().isHover()) fold.playFromStart();
    }

    private void fold() {
        if (!showing || panel.root().isHover()) return;
        panel.autoFold();
        if (feed.snapshot().hide() && feed.snapshot().running().isEmpty()) hide();
    }

    private void hide() {
        showing=false;
        feed.requested(false);
        fold.stop();
        cancelResult();
        if (handle!=null) handle.hide();
    }

    private void notify(WatcherFeed.Task task,int seconds) {
        if (bubble==null || bubble.state()==OverlayState.DISPOSED) count=0;
        count++;
        var actions=new ArrayList<Notice.Action>();
        if (task.action()!=null) actions.add(new Notice.Action(task.action(),()->feed.act(task.id())));
        actions.add(new Notice.Action(count==1 ? "查看" : "查看 "+count,()->{
            open();
            panel.select(task.state().equals("STALLED"));
        }));
        var level=switch(task.state()) {
            case "SUCCESS" -> Notice.Level.SUCCESS;
            case "ERROR" -> Notice.Level.ERROR;
            default -> Notice.Level.WARNING;
        };
        bubble=scope.showNotice("result",new Notice(task.name(),task.detail(),level,actions,
                java.time.Duration.ofSeconds(seconds),"results"));
    }

    private void clearBubble() {
        if (bubble!=null) bubble.dispose();
        bubble=null;
    }

    void close() {
        fold.stop();
        message.stop();
        cancelResult();
        clearBubble();
        if (handle!=null) handle.dispose();
    }
}
