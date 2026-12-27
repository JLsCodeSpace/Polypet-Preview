package cn.edu.buaa.soft.polypet.plugin.watcher;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static cn.edu.buaa.soft.polypet.plugin.watcher.TaskManager.State.*;

class ProgressGuardTest {
    @Test void oneAlertPerEpisodeAndNoFalseHistory() {
        var guard=new ProgressGuard();
        var manager=new TaskManager();
        var alerts=new ArrayList<TaskManager.Row>();
        String id="dl-test";
        for(int i=0;i<40;i++) {
            int received=i<12 ? 10 : 11;
            var state=i>=25 ? Download.State.PAUSED : Download.State.ACTIVE;
            var row=manager.download(id,new Download("a",received,-1,state),i*1000L);
            manager.put(row);
            guard.observe(row,received);
            guard.check(manager.list(true),row.seen(),10,alerts::add);
            assertEquals(i<10 ? 0 : i<22 ? 1 : 2,alerts.size());
            assertEquals((i>=10 && i<12) || (i>=22 && i<25),guard.display(row).detail().contains("进度未更新"));
        }
        assertEquals(STALLED,alerts.getFirst().state());
        assertTrue(manager.list(false).isEmpty());
        assertEquals(PAUSED,manager.list(true).getFirst().state());
        guard.reset();
        assertFalse(guard.check(manager.list(true),50000,0,alerts::add));
    }
}
