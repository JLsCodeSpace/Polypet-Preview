package cn.edu.buaa.soft.polypet.plugin.watcher;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** 停滞是提醒，不是任务终态。以实际进度为准，同一段停滞只发一次。 */
final class ProgressGuard {
    private record Mark(Object value,long since,boolean warned) {}
    private final Map<String,Mark> marks=new HashMap<>();

    void observe(TaskManager.Row row,Object value) {
        if (row.state()!=TaskManager.State.LIVE || value==null) {
            marks.remove(row.id());
            return;
        }
        Mark previous=marks.get(row.id());
        if (previous==null || !previous.value.equals(value))
            marks.put(row.id(),new Mark(value,row.seen(),false));
    }

    boolean check(List<TaskManager.Row> running,long now,int seconds,Consumer<TaskManager.Row> notify) {
        marks.keySet().retainAll(running.stream().map(TaskManager.Row::id).collect(java.util.stream.Collectors.toSet()));
        if (seconds==0) return false;
        boolean changed=false;
        for (var row:running) {
            Mark m=marks.get(row.id());
            if (m==null || m.warned || now-m.since<seconds*1000L) continue;
            marks.put(row.id(),new Mark(m.value,m.since,true));
            var text="已 "+seconds+" 秒未见进度更新，仍在监看";
            notify.accept(new TaskManager.Row(row.id(),row.name(),text,row.progress(),TaskManager.State.STALLED,now));
            changed=true;
        }
        return changed;
    }

    TaskManager.Row display(TaskManager.Row row) {
        var mark=marks.get(row.id());
        if (mark==null || !mark.warned || !row.active()) return row;
        return new TaskManager.Row(row.id(),row.name(),"进度未更新  ·  "+row.detail(),row.progress(),row.state(),row.seen());
    }
    void reset() { marks.clear(); }
}
