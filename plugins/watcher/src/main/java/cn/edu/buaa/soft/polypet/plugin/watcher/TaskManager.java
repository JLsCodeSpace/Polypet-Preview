package cn.edu.buaa.soft.polypet.plugin.watcher;


import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;

/** 由 FX 线程串行更新。来源和实例号共同确定身份，文件名变化不会拆出新任务。 */
final class TaskManager {
    enum State { LIVE, PAUSED, PARTIAL, SUCCESS, ERROR, STOPPED, LOST, ENDED, STALLED }
    record Row(String id, String name, String detail, double progress, State state, long seen) {
        boolean active() { return state == State.LIVE || state == State.PAUSED; }
        boolean local() { return id.startsWith("proc-") || id.startsWith("file-"); }
        String source() {
            if (id.startsWith("proc-")) return "进程";
            if (id.startsWith("file-")) return "文件";
            if (id.startsWith("dl-")) return "下载";
            if (id.startsWith("cmd-")) return "终端";
            return id.startsWith("web-oj-") || name.startsWith("Accoding ·")
                    || name.startsWith("洛谷 ·") || name.startsWith("希冀 ·") ? "评测" : "网页";
        }
    }

    private final LinkedHashMap<String, Row> rows = new LinkedHashMap<>();
    private String pinned;

    // 只按任务 ID 置顶。两个同名任务可以同时被跟踪，结束时自动释放置顶。
    void togglePin(String id) {
        var row = rows.get(id);
        if (row == null || !row.active()) return;
        pinned = id.equals(pinned) ? null : id;
    }

    boolean pinned(String id) { return id.equals(pinned); }
    private final java.util.Map<String, Sample> speeds = new java.util.HashMap<>();
    private record Sample(long bytes, long time, double rate) {}

    // 适配器将不同来源的状态转换成统一视图。测速使用单调时间，暂停后重新采样。
    Row download(String id, Download d, long now) {
        State state = switch (d.state()) {
            case ACTIVE -> State.LIVE;
            case PAUSED -> State.PAUSED;
            case COMPLETE -> State.SUCCESS;
            case INTERRUPTED -> State.ERROR;
            case CANCELLED -> State.STOPPED;
        };
        String detail = switch (d.state()) {
            case COMPLETE -> "下载完成";
            case PAUSED -> "已暂停";
            case INTERRUPTED -> "下载中断";
            case CANCELLED -> "已取消";
            case ACTIVE -> "下载中";
        };
        if (!d.hasByteCounts()) {
            // 比例与单位无关，仍可显示进度。文件名确定前的测速样本也不能继续使用。
            speeds.remove(id);
            return new Row(id, d.name(), detail, d.progress(), state, now);
        }
        detail += "  ·  " + size(d.received());
        if ((state == State.LIVE || state == State.PAUSED) && d.total() > 0)
            detail = size(d.received()) + " / " + size(d.total()) + (state == State.PAUSED ? "  ·  已暂停" : "");
        if (state == State.LIVE) {
            Sample s = speeds.get(id);
            if (s == null || now-s.time > 10000 || d.received() < s.bytes) {
                s = new Sample(d.received(), now, 0);
            } else if (now-s.time >= 500) {
                double rate = (d.received()-s.bytes)*1000.0/(now-s.time);
                s = new Sample(d.received(), now, rate);
            }
            speeds.put(id, s);
            if (s.rate > 0) {
                detail += "  ·  " + size(s.rate) + "/s";
                if (d.total() > d.received()) {
                    long left = (long)Math.ceil((d.total()-d.received())/s.rate);
                    detail += left < 60 ? "  ·  约 " + left + " 秒" : "  ·  约 " + (long)Math.ceil(left/60.0) + " 分";
                }
            }
        } else speeds.remove(id);
        return new Row(id, d.name(), detail, d.progress(), state, now);
    }

    private String size(double bytes) {
        if (bytes < 1024) return "%.0f B".formatted(bytes);
        if (bytes >= 1073741824) return "%.2f GiB".formatted(bytes/1073741824);
        return bytes < 1048576 ? "%.1f KiB".formatted(bytes/1024) : "%.1f MiB".formatted(bytes/1048576);
    }

    // 每轮最多保留一个训练样本，心跳重复上报时覆盖当前轮。
    private final java.util.Map<String, LinkedHashMap<String, Double>> curves = new java.util.HashMap<>();

    List<Double> curve(String id) {
        var points = curves.get(id);
        return points == null ? List.of() : List.copyOf(points.values());
    }

    void sample(String id, String metric) {
        Row last = rows.get(id);
        if (last != null && !last.active() && last.state != State.LOST) return;
        if (metric == null || !metric.contains(" loss ")) return;
        String[] parts = metric.split(" loss ");
        var points = curves.computeIfAbsent(id, ignored -> new LinkedHashMap<>());
        points.put(parts[0], Double.valueOf(parts[1]));
        if (points.size() > 60) points.pollFirstEntry();
    }

    boolean put(Row row) {
        // 同一命令或评测的终态不可被迟到的心跳覆盖。下载支持原 ID 恢复，断线也可恢复。
        var last = rows.get(row.id);
        if (last != null && !last.active() && last.state != State.LOST && !row.id.startsWith("dl-"))
            return false;
        Row previous = rows.put(row.id, row);
        if (!row.active() && pinned(row.id)) pinned = null;
        if (previous != null && previous.state == row.state) return false;
        if (!row.active() || previous == null || !previous.active()) rows.putFirst(row.id, row);
        int count = 0;
        var it = rows.values().iterator();
        while (it.hasNext()) {
            Row item = it.next();
            if (!item.active() && ++count > 20) {
                curves.remove(item.id);
                it.remove();
            }
        }
        return previous == null || !row.active() || previous.state == State.LOST;
    }

    void filter(WatcherSettings settings) {
        for (Row row : List.copyOf(rows.values())) {
            if (row.active() && !settings.allow(row.id,row.name)) {
                if (pinned(row.id)) pinned = null;
                speeds.remove(row.id);
                curves.remove(row.id);
                rows.remove(row.id);
            }
        }
    }

    boolean expire(long now, Consumer<Row> onLost) {
        boolean changed = false;
        for (Row row : List.copyOf(rows.values())) {
            // 站点评测会跨页，浏览器也可能限制后台定时器。不能沿用下载的短心跳。
            boolean judge = row.id.startsWith("web-oj-");
            if (row.active() && !row.local() && now-row.seen > (judge ? 3_600_000 : 15_000)) {
                speeds.remove(row.id);
                var lost = new Row(row.id, row.name, judge ? "评测等待超时，请查看记录" : "同步中断，请检查连接", -1, State.LOST, now);
                put(lost);
                onLost.accept(lost);
                changed = true;
            }
        }
        return changed;
    }

    List<Row> list(boolean active) {
        var list = rows.values().stream().filter(r -> r.active() == active);
        if (active && pinned != null) list = list.sorted(java.util.Comparator.comparing(r -> !pinned(r.id)));
        return list.toList();
    }

    void clearHistory() {
        rows.values().removeIf(r -> !r.active());
        curves.keySet().retainAll(rows.keySet());
    }
}
