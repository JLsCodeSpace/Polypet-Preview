package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 串行采样与选窗。窗口源和最近目标只由这个工作线程访问，界面只收到不可变快照。 */
final class WindowMonitor {
    record Choices(List<WindowSnapshot> windows, WindowSnapshot selected, boolean failed) { }
    private record Confirmation(Binding binding, Runnable accept) { }

    private final Context ctx;
    private final Supplier<ForegroundWindowSource> factory;
    private final TargetTracker tracker = new TargetTracker();
    private final AtomicReference<Confirmation> pending = new AtomicReference<>();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("polypet-window-notes-monitor").factory());
    private volatile Set<WindowSnapshot.Identity> watched = Set.of();
    private volatile long sequence;
    private ForegroundWindowSource source;
    private boolean reported;

    WindowMonitor(Context ctx, Supplier<ForegroundWindowSource> factory) {
        this.ctx = ctx;
        this.factory = factory;
    }

    void start(BiConsumer<ForegroundWindowSource.Sample, Set<WindowSnapshot.Identity>> observer) {
        worker.scheduleWithFixedDelay(() -> {
            // 只用登记回执之后开始的采样，不能拿排队中的旧前台确认新页。
            var request = pending.get();
            var closed = new HashSet<WindowSnapshot.Identity>();
            ForegroundWindowSource.Sample sample;
            try {
                for (var instance : watched) {
                    if (!source().alive(instance)) {
                        closed.add(instance);
                    }
                }
                sample = source().foreground();
            } catch (RuntimeException | LinkageError failure) {
                report();
                sample = ForegroundWindowSource.Sample.of(ForegroundWindowSource.Kind.UNKNOWN);
            }
            tracker.observe(sample);
            var result = sample;
            var expired = Set.copyOf(closed);
            long ticket = ++sequence;
            ctx.ui(() -> {
                // 界面繁忙时跳过过期采样，避免在切换完成后重放旧窗口。
                if (!worker.isShutdown() && ticket == sequence) {
                    observer.accept(result, expired);
                    confirmIfMatched(request, result);
                }
            });
        }, 0, 170, TimeUnit.MILLISECONDS);
    }

    void watch(Set<WindowSnapshot.Identity> instances) {
        watched = instances;
    }

    void choices(Consumer<Choices> accept) {
        submit(() -> {
            try {
                tracker.observe(source().foreground());
                var windows = source().windows();
                var selection = new Choices(windows, tracker.selected(windows).orElse(null), false);
                ctx.ui(() -> accept.accept(selection));
            } catch (RuntimeException | LinkageError failure) {
                report();
                ctx.ui(() -> accept.accept(new Choices(List.of(), null, true)));
            }
        });
    }

    /** 每个会话仅有一个当前页。立即复核，遇到本程序菜单等临时窗口时由后续采样继续确认。 */
    Disposable confirm(Note note, Runnable accept) {
        var request = new Confirmation(note.binding(), accept);
        pending.set(request);
        submit(() -> {
            if (pending.get() != request) return;
            try {
                long ticket = sequence;
                var sample = source().foreground();
                ctx.ui(() -> {
                    if (!worker.isShutdown() && ticket == sequence) confirmIfMatched(request, sample);
                });
            } catch (RuntimeException | LinkageError failure) {
                report();
            }
        });
        return () -> pending.compareAndSet(request, null);
    }

    private void confirmIfMatched(Confirmation request, ForegroundWindowSource.Sample sample) {
        if (request != null && sample.kind() == ForegroundWindowSource.Kind.EXTERNAL
                && request.binding().matches(sample.window()) && pending.compareAndSet(request, null)) {
            request.accept().run();
        }
    }

    void validate(WindowSnapshot.Identity id, Consumer<Boolean> result) {
        submit(() -> {
            try {
                boolean alive = source().alive(id);
                ctx.ui(() -> result.accept(alive));
            } catch (RuntimeException | LinkageError failure) {
                report();
                ctx.ui(() -> result.accept(false));
            }
        });
    }

    private ForegroundWindowSource source() {
        if (source == null) {
            source = factory.get();
        }
        return source;
    }

    private void report() {
        if (!reported) {
            reported = true;
            ctx.logger().error("无法查询 Windows 前台窗口，已跳过无法确认的目标", null);
        }
    }

    private void submit(Runnable task) {
        try {
            worker.execute(task);
        } catch (RejectedExecutionException stopped) {
            // 已停用，窗口会随会话撤销。
        }
    }

    void stop() {
        pending.set(null);
        worker.shutdownNow();
    }
}
