package cn.edu.buaa.soft.polypet.plugin.focus;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.study.*;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** 计时与桌宠窗口分开，重建界面不会重置时间。 */
public final class FocusCore implements Plugin<Void>, FocusQueryService, FocusControlService {
    private List<Round> history = List.of();
    private Preferences preferences = new Preferences(120, 5, 15, 4, true);
    private Phase phase = Phase.IDLE;
    private Round round;
    private final java.util.function.LongSupplier clock, wall;
    private long since, base, tick, rest, last;
    private Context ctx;
    private ExecutorService writer;
    private FocusStore store;
    private String warning = "";
    private volatile String writeError = "";
    private boolean stopped;

    /** 从实例目录恢复快照并注册服务。读取失败时中止挂载，保留原文件。 */
    @Override
    public void apply(Context context, Void config) throws Exception {
        ctx = context;
        store = new FocusStore(ctx.dataDir());
        store.load().ifPresent(this::restore);
        ctx.effect(() -> {
            writer = Executors.newSingleThreadExecutor();
            return this::stop;
        });
        ctx.provide(FocusQueryService.KEY, this);
        ctx.provide(FocusControlService.KEY, this);
        ctx.setInterval(Duration.ofSeconds(1), this::pulse);
        ctx.setInterval(Duration.ofSeconds(10), this::checkpoint);
    }

    private void stop() {
        synchronized (this) {
            stopped = true;
            save();
            writer.shutdown();
        }
        writer.close();
    }

    void restore(State state) {
        if (state.history().stream().anyMatch(r -> r.segments().isEmpty())) {
            throw new IllegalArgumentException("历史任务缺少专注片段，请检查 focus.json");
        }
        history = state.history();
        preferences = state.preferences();
        if (state.phase() == Phase.FOCUSING || state.phase() == Phase.PAUSED) {
            round = state.current();
            phase = Phase.PAUSED;
            warning = "已恢复上次进度，可继续或结束";
        }
    }

    private synchronized void checkpoint() {
        if (!stopped && (phase == Phase.FOCUSING || !writeError.isEmpty())) save();
    }

    private void save() {
        if (writer == null) return;
        State data = snapshot();
        writer.execute(() -> {
            try {
                store.save(data);
                writeError = "";
            } catch (Exception e) {
                writeError = "进度未保存，请检查磁盘权限";
                ctx.logger().error(writeError, e);
            }
        });
    }

    /** 内核反射创建，测试可单独提供时钟。 */
    public FocusCore() { this(() -> System.nanoTime() / 1_000_000, System::currentTimeMillis); }

    FocusCore(java.util.function.LongSupplier clock, java.util.function.LongSupplier wall) {
        this.clock = clock;
        this.wall = wall;
    }

    private long now() { return clock.getAsLong(); }

    private void beginSegment() {
        warning = "";
        since = wall.getAsLong();
        tick = last = now();
        base = round.duration();
        phase = Phase.FOCUSING;
    }

    private Round live(long time) {
        if (phase != Phase.FOCUSING) return round;
        long elapsed = Math.max(0, time - tick);
        if (round.plan() > 0) elapsed = Math.min(elapsed, round.plan() - base);
        var parts = new ArrayList<>(round.segments());
        parts.add(new Segment(since, since + elapsed));
        return new Round(round.id(), round.name(), round.category(), round.plan(), 0, false, parts);
    }

    /** {@inheritDoc} */
    @Override
    public synchronized State snapshot() {
        long time = now();
        Round r = live(time);
        long value = phase == Phase.RESTING ? Math.max(0, rest - time)
                : r == null ? 0 : r.plan() == 0 ? r.duration() : r.plan() - r.duration();
        return new State(phase, r, value, history, writeError.isEmpty() ? warning : writeError, preferences);
    }

    /** {@inheritDoc} */
    @Override
    public synchronized void configure(Preferences value) {
        if (stopped || phase != Phase.IDLE) return;
        preferences = Objects.requireNonNull(value);
        changed();
    }

    /** {@inheritDoc} */
    @Override
    public synchronized void start(String name, String category, int minutes) {
        if (stopped || (phase != Phase.IDLE && phase != Phase.COMPLETED && phase != Phase.REST_COMPLETED)) return;
        if (name == null || category == null || minutes < 0 || minutes > 180 || name.length() > 50) throw new IllegalArgumentException("任务参数无效");
        round = new Round(UUID.randomUUID().toString(), name.isBlank() ? "自由专注" : name.strip(),
                category, minutes * 60000L, 0, false, List.of());
        beginSegment();
        changed();
    }

    synchronized void pulse() {
        if (stopped) return;
        long time = now();
        if (phase == Phase.RESTING && time >= rest) {
            phase = Phase.REST_COMPLETED;
            changed();
        } else if (phase == Phase.FOCUSING) {
            if (time - last > 30000 || Math.abs(wall.getAsLong() - since - (time - tick)) > 30000) {
                round = live(last);
                phase = Phase.PAUSED;
                warning = "计时出现中断，已暂停";
                changed();
            } else if (round.plan() > 0 && time - tick >= round.plan() - base) {
                finish(true);
            }
            last = time;
        }
    }

    private void finish(boolean complete) {
        warning = "";
        Round r = live(now());
        long end = complete && r.plan() > 0 ? r.segments().getLast().end() : wall.getAsLong();
        round = new Round(r.id(), r.name(), r.category(), r.plan(), end, complete, r.segments());
        var updated = new ArrayList<>(history);
        updated.add(round);
        history = List.copyOf(updated);
        phase = Phase.COMPLETED;
        changed();
    }

    /** {@inheritDoc} */
    @Override
    public synchronized void command(String id, Command action) {
        Objects.requireNonNull(action);
        pulse();
        if (stopped || round == null || !round.id().equals(id)) return;
        switch (action) {
            case PAUSE -> {
                if (phase != Phase.FOCUSING) return;
                round = live(now());
                phase = Phase.PAUSED;
            }
            case RESUME -> {
                if (phase != Phase.PAUSED) return;
                beginSegment();
            }
            case END -> {
                if (phase == Phase.FOCUSING || phase == Phase.PAUSED) finish(round.plan() == 0);
                return;
            }
            case REST -> {
                if (phase != Phase.COMPLETED) return;
                rest = now() + snapshot().breakMinutes() * 60000L;
                phase = Phase.RESTING;
            }
            case DISMISS -> {
                if (phase == Phase.FOCUSING || phase == Phase.PAUSED) return;
                round = null;
                phase = Phase.IDLE;
            }
        }
        changed();
    }

    private void changed() {
        save();
        if (ctx != null) ctx.emit(CHANGED, snapshot());
    }
}
