package cn.edu.buaa.soft.polypet.plugin.watcher;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TaskManagerTest {
    @Test void htmlProgressDoesNotTreatResourceCountsAsBytes() {
        var m = new TaskManager();
        // 保存完整网页时，主文档和 9 个资源会让浏览器上报 10/10。
        var done = m.download("dl-page", new Download("迭代2.html", 10, 10, Download.State.COMPLETE), 0);
        assertEquals("下载完成", done.detail());
        assertEquals(1, done.progress());
        assertEquals(TaskManager.State.SUCCESS, done.state());

        m.download("dl-live", new Download("page.HTM", 1, 10, Download.State.ACTIVE), 0);
        var live = m.download("dl-live", new Download("page.HTM", 5, 10, Download.State.ACTIVE), 1000);
        assertEquals("下载中", live.detail());
        assertEquals(.5, live.progress());
        var paused = m.download("dl-live", new Download("page.HTM", 5, 10, Download.State.PAUSED), 2000);
        assertEquals("已暂停", paused.detail());
        var small = m.download("dl-file", new Download("page.html.txt", 10, 10, Download.State.COMPLETE), 0);
        assertTrue(small.detail().endsWith("10 B"));
    }

    @Test void pinIsBoundToIdAndIsRemovedOnCompletionOrFiltering() {
        var m = new TaskManager();
        var d = new Download("data.zip", 10, 100, Download.State.ACTIVE);
        m.put(m.download("dl-a", d, 0));
        m.togglePin("dl-a");
        m.put(m.download("dl-b", d, 20));
        assertEquals("dl-a", m.list(true).getFirst().id());
        m.togglePin("dl-b");
        assertFalse(m.pinned("dl-a"));
        m.togglePin("dl-b");
        assertFalse(m.pinned("dl-b"));
        m.togglePin("dl-a");
        var done = m.download("dl-a", new Download("data.zip",100,100, Download.State.COMPLETE), 100);
        assertTrue(m.put(done));
        assertFalse(m.put(done));
        assertFalse(m.pinned("dl-a"));
        assertEquals("dl-b", m.list(true).getFirst().id());
        m.togglePin("dl-b");
        m.filter(new WatcherSettings(false,true,true,true,true,true,true,true,true,true,true,false,6,true));
        assertTrue(m.list(true).isEmpty());
        assertFalse(m.pinned("dl-b"));
        assertEquals(1, m.list(false).size());
    }

    @Test void lostCanRecoverButLateProgressCannotUndoVerdict() {
        var m = new TaskManager();
        String id = "web-oj-123";
        var wait = new PageTask("洛谷 · P1000","Pending",PageTask.Status.WATCHING);
        m.put(TaskFeed.page(id,wait,10));
        m.togglePin(id);
        assertTrue(m.expire(3_600_011, r -> assertFalse(m.pinned(id))));
        assertTrue(m.put(TaskFeed.page(id,wait,3_600_012)));
        var ac = new PageTask("洛谷 · P1000","AC",PageTask.Status.ACCEPTED);
        assertTrue(m.put(TaskFeed.page(id,ac,3_600_013)));
        assertFalse(m.put(TaskFeed.page(id,wait,3_600_014)));
        assertFalse(m.put(TaskFeed.page(id,ac,3_600_015)));
        assertTrue(m.list(true).isEmpty());
        assertEquals("评测", m.list(false).getFirst().source());
    }

    @Test void verdictClosesOnlyItsOwnTask() {
        var m = new TaskManager();
        var pending = new PageTask("OJ","Judging",PageTask.Status.WATCHING);
        m.put(TaskFeed.page("web-1",pending,0));
        m.put(TaskFeed.page("web-2",pending,0));
        var partial = new PageTask("洛谷","PC",PageTask.Status.PARTIAL);
        assertTrue(m.put(TaskFeed.page("web-1",partial,1)));
        assertEquals(TaskManager.State.PARTIAL,m.list(false).getFirst().state());
        assertEquals("web-2",m.list(true).getFirst().id());
        assertEquals(TaskManager.State.ERROR,TaskFeed.page("web-2",
                new PageTask("Accoding","WA",PageTask.Status.REJECTED),2).state());
    }

    @Test void judgeCanWaitThroughLongQueue() {
        var m = new TaskManager();
        var task = new PageTask("OJ","Pending",PageTask.Status.WATCHING);
        m.put(TaskFeed.page("web-oj-demo",task,0));
        m.put(TaskFeed.page("web-manual",task,0));
        var losses = new java.util.ArrayList<TaskManager.Row>();
        assertTrue(m.expire(16_000, losses::add));
        assertEquals("web-manual", losses.getFirst().id());
        assertFalse(m.expire(1_800_000, losses::add));
        assertEquals("web-oj-demo",m.list(true).getFirst().id());
        assertTrue(m.expire(3_600_001, losses::add));
        assertEquals(2, losses.size());
        assertEquals(TaskManager.State.LOST, losses.getLast().state());
        assertFalse(m.expire(7_200_001, losses::add));
    }

    @Test void independentIdsAndRecovery() {
        var m = new TaskManager();
        var d = new Download("a", 0, 100, Download.State.ACTIVE);
        m.put(m.download("dl-1",d,0));
        m.put(m.download("dl-2",d,5000));
        assertEquals(2,m.list(true).size());
        assertTrue(m.expire(16000, r -> assertEquals("dl-1",r.id())));
        assertEquals(1,m.list(false).size());
        m.put(m.download("dl-1",d,17000));
        assertEquals(2,m.list(true).size());
        assertTrue(m.list(false).isEmpty());
    }

    @Test void computesApproximateTimeAndResetsOnPause() {
        var m = new TaskManager();
        var d = new Download("a",1024,4096,Download.State.ACTIVE);
        m.download("a",d,0);
        var next = new Download("a",2048,4096,Download.State.ACTIVE);
        assertTrue(m.download("a",next,1000).detail().contains("约 2 秒"));
        m.download("a",new Download("a",2048,4096,Download.State.PAUSED),2000);
        assertFalse(m.download("a",next,3000).detail().contains("/s"));
    }

    @Test void lossSamplesIgnoreDuplicateHeartbeats() {
        var m = new TaskManager();
        m.sample("cmd-1","1/2 loss 0.8");
        m.sample("cmd-1","1/2 loss 0.8");
        m.sample("cmd-1","2/2 loss 0.4");
        assertEquals(java.util.List.of(0.8,0.4),m.curve("cmd-1"));
        assertThrows(IllegalArgumentException.class, () -> new CommandTask("x",CommandTask.Phase.RUNNING,0,null,"1/2 loss .."));
    }

    @Test void limitsHistoryAndKeepsActive() {
        var m = new TaskManager();
        var c = new CommandTask("train",CommandTask.Phase.RUNNING,10,null,"1/5 loss 0.5");
        assertEquals(.2,c.progress());
        m.put(TaskFeed.command("cmd-test",c,0));
        for (int i=0;i<25;i++)
            m.put(TaskFeed.page("web-"+i,new PageTask("题目","AC",PageTask.Status.CHANGED),i));
        assertEquals(20,m.list(false).size());
        m.clearHistory();
        assertEquals(1,m.list(true).size());
        assertThrows(IllegalArgumentException.class, () -> new PageTask("x","a".repeat(101),PageTask.Status.CHANGED));
    }
}
