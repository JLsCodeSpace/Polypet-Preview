package cn.edu.buaa.soft.polypet.plugin.activity;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.study.*;
import cn.edu.buaa.soft.polypet.api.service.study.ActivityQueryService.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** 一个桶只属于一个任务或普通时段，日报合并所有桶。 */
public final class ActivityCore implements Plugin<Void>, ActivityQueryService, ActivityRecorder, ActivityControlService {
    private final NavigableMap<Long, Map<String, Bucket>> counts = new TreeMap<>();
    private final List<Range> coverage = new ArrayList<>();
    private boolean paused, connected, stopped;
    private long since;
    private volatile String warning = "";

    /** 建立空的分钟索引，挂载时再恢复历史。 */
    public ActivityCore() {}

    /** 从实例目录恢复快照并注册服务。读取失败时中止挂载，保留原文件。 */
    @Override
    public void apply(Context ctx, Void config) throws Exception {
        var store = new ActivityStore(ctx.dataDir());
        store.load().ifPresent(saved -> {
            paused = saved.paused();
            coverage.addAll(saved.ranges());
            for (var b : saved.buckets()) minuteBuckets(b.minute()).put(b.session(), b);
        });
        Runnable save = () -> {
            try {
                Data data = read(0, Long.MAX_VALUE);
                store.save(data);
                warning = "";
            } catch (Exception e) {
                warning = "活动数据保存失败，请检查磁盘权限";
                ctx.logger().error(warning, e);
            }
        };
        ctx.effect(() -> {
            var queue = Executors.newSingleThreadExecutor();
            ctx.setInterval(Duration.ofSeconds(15), () -> {
                synchronized (this) { if (!stopped) queue.execute(save); }
            });
            return () -> {
                synchronized (this) {
                    connect(false);
                    stopped = true;
                    queue.execute(save);
                    queue.shutdown();
                }
                queue.close();
            };
        });
        ctx.provide(ActivityQueryService.KEY, this);
        ctx.provide(ActivityRecorder.KEY, this);
        ctx.provide(ActivityControlService.KEY, this);
    }

    /** {@inheritDoc} */
    @Override
    public synchronized void connect(boolean available) {
        if (stopped) return;
        connected = available;
        long now = System.currentTimeMillis();
        if (since != 0 && (!available || paused)) {
            coverage.add(new Range(since, Math.max(since, now)));
            since = 0;
        }
        if (since == 0 && connected && !paused) since = now;
    }

    /** {@inheritDoc} */
    @Override
    public synchronized void pause(boolean value) {
        if (stopped || paused == value) return;
        paused = value;
        connect(connected);
    }

    /** {@inheritDoc} */
    @Override
    public synchronized void tap(long time, boolean keyboard, String session) {
        if (since == 0 || time < since) return;
        long minute = time / 60000 * 60000;
        var buckets = minuteBuckets(minute);
        var b = buckets.getOrDefault(session, new Bucket(minute, session, 0, 0));
        buckets.put(session, new Bucket(minute, session, b.keyboard() + (keyboard ? 1 : 0),
                b.mouse() + (keyboard ? 0 : 1)));
    }

    private Map<String, Bucket> minuteBuckets(long minute) {
        return counts.computeIfAbsent(minute, ignored -> new HashMap<>());
    }

    /** {@inheritDoc} */
    @Override
    public synchronized Data read(long from, long to) {
        if (to < from) throw new IllegalArgumentException("查询区间倒置");
        if (from == to) return new Data(List.of(), List.of(), paused, connected, warning);
        var ranges = new ArrayList<Range>();
        for (Range range : coverage) {
            if (range.end() > from && range.start() < to) ranges.add(range);
        }
        long now = System.currentTimeMillis();
        if (since != 0 && since < to && now > from && now > since) ranges.add(new Range(since, now));
        var buckets = new ArrayList<Bucket>();
        for (var minute : counts.subMap(from, to).values()) buckets.addAll(minute.values());
        return new Data(buckets, ranges, paused, connected, warning);
    }

    /** {@inheritDoc} */
    @Override
    public synchronized boolean paused() {
        return paused;
    }
}
