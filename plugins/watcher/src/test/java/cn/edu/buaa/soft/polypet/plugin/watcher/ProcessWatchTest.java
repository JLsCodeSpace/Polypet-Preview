package cn.edu.buaa.soft.polypet.plugin.watcher;

import org.junit.jupiter.api.Test;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class ProcessWatchTest {
    @Test void currentProcessMetricsAndDetachAreReadOnly() throws Exception {
        var p = new ProcessWatch(ProcessWatch.inspect(ProcessHandle.current()).orElseThrow());
        var rows = new LinkedBlockingQueue<TaskManager.Row>();
        var messages = new LinkedBlockingQueue<String>();
        try (var monitor=new LocalMonitor(rows::add,Runnable::run, messages::add)) {
            monitor.start(p,messages::add);
            var row=rows.poll(5,TimeUnit.SECONDS);
            assertTrue(row.active());
            assertTrue(row.detail().contains("CPU"));
            System.out.println("采样 "+row.detail());
            assertEquals("",messages.poll(3,TimeUnit.SECONDS));
            monitor.start(p,messages::add);
            assertTrue(messages.poll(3,TimeUnit.SECONDS).contains("已在"));
            monitor.stop(row.id());
            TaskManager.Row next;
            do { next=rows.poll(3,TimeUnit.SECONDS); } while(next!=null && next.active());
            assertEquals(TaskManager.State.STOPPED,next.state());
            assertTrue(ProcessHandle.current().isAlive());
        }
    }

    public static void main(String[] args) throws Exception { System.in.read(); }

    @Test void watchesAlreadyStartedProcessAndLeavesExitStatusUnknown() throws Exception {
        var command=java.nio.file.Path.of(System.getProperty("java.home"),"bin","java").toString();
        var child=new ProcessBuilder(command,"-cp",System.getProperty("java.class.path"),getClass().getName()).start();
        try {
            var info=ProcessWatch.inspect(child.toHandle()).orElseThrow();
            var task=new ProcessWatch(info);
            assertTrue(task.sample("proc-a",1000).active());
            child.getOutputStream().close();
            assertTrue(child.waitFor(10,TimeUnit.SECONDS));
            var row=task.sample("proc-a",2000);
            assertEquals(TaskManager.State.ENDED,row.state());
            assertFalse(row.detail().contains("成功"));
        } finally { child.destroy(); }
    }
}
