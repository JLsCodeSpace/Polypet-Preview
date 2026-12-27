package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.api.service.watcher.WatcherFeed;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.*;

class WatchSessionTest {
    @Test void missingOrThrowingViewDoesNotStopTasks() {
        var session = new WatchSession();
        session.download("dl-test", new Download("sample", 1, 100, Download.State.ACTIVE));
        session.pin("dl-test");
        var old = session.subscribe(change -> { throw new IllegalStateException("测试视图故障"); });
        session.download("dl-test", new Download("sample", 42, 100, Download.State.ACTIVE));
        assertEquals(.42, session.snapshot().running().getFirst().progress());
        assertTrue(session.snapshot().running().getFirst().pinned());
        var events = new ArrayList<WatcherFeed.Change>();
        var next = session.subscribe(events::add);
        old.dispose();
        assertTrue(events.isEmpty());
        var done = new Download("sample", 100, 100, Download.State.COMPLETE);
        session.download("dl-test", done);
        session.download("dl-test", done);
        assertEquals(1, events.stream().filter(e -> e.kind() == WatcherFeed.Kind.ANNOUNCE).count());
        next.dispose();
        session.subscribe(events::add).dispose();
        assertEquals(1, session.snapshot().history().size());
        assertTrue(session.snapshot().running().isEmpty());
    }

    @Test void reconnectKeepsLiveSamplesAndRejectsSecondSubscriber() {
        var session = new WatchSession();
        var first = session.subscribe(change -> {});
        assertThrows(IllegalStateException.class, () -> session.subscribe(change -> {}));
        session.command("cmd-1", new CommandTask("python", CommandTask.Phase.RUNNING, 1, null, "1/3 loss 0.8"));
        first.dispose();
        session.command("cmd-1", new CommandTask("python", CommandTask.Phase.RUNNING, 2, null, "2/3 loss 0.4"));
        var attached = session.subscribe(change -> fail("不重播早先通知"));
        assertEquals(java.util.List.of(.8,.4), session.snapshot().running().getFirst().curve());
        attached.dispose();
        session.stop();
    }
}
