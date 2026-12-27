package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.BailKey;
import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.WaterfallKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.*;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class CallbackLifecycleTest {
    private static final EventKey<String> NOTICE = EventKey.of("test/notice", String.class);
    private static final BailKey<String, String> CLAIM = BailKey.of("test/claim", String.class, String.class);
    private static final WaterfallKey<String, String> FILTER = WaterfallKey.of("test/filter", String.class, String.class);
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void childAndParentCallbacksWaitForSuccessfulInitialization(boolean succeeds) throws Exception {
        var emitter = new AtomicReference<Context>();
        var subscribed = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        List<String> calls = new CopyOnWriteArrayList<>();
        var ticks = new AtomicInteger();
        try (var app = new KernelTestSupport(home, plugin("emitter"), plugin("feature"))) {
            app.mount("emitter", (ctx, config) -> emitter.set(ctx));
            var config = new KernelTestSupport.ActionConfig((ctx, ignored) -> {
                ctx.ui(() -> calls.add("first"));
                ctx.plugin((child, settings) -> {
                    child.on(NOTICE, calls::add);
                    child.on(CLAIM, value -> value);
                    child.on(FILTER, (value, next) -> value);
                    child.ui(() -> calls.add(child.entryId()));
                }, null);
                ctx.ui(() -> calls.add("last"));
                ctx.setTimeout(Duration.ZERO, ticks::incrementAndGet);
                ctx.setTimeout(Duration.ZERO, () -> ticks.addAndGet(100)).dispose();
                subscribed.countDown();
                await(release);
                if (!succeeds) throw new IllegalStateException("初始化失败");
            });
            var mount = app.kernel.mount(new KernelEntry("my-feature", "feature", config, true));
            try {
                await(subscribed);
                Context source = emitter.get();
                source.emit(NOTICE, "early");
                assertNull(source.bail(CLAIM, "early"));
                assertEquals("default", source.waterfall(FILTER, "early", () -> "default"));
                app.drainUi();
                app.kernel.timers().submit(() -> {}).get(5, TimeUnit.SECONDS);
                assertTrue(calls.isEmpty());
                assertEquals(0, ticks.get());
            } finally {
                release.countDown();
            }

            assertEquals(succeeds ? ACTIVE : FAILED, finish(mount).status());
            app.drainUi();
            app.kernel.timers().submit(() -> {}).get(5, TimeUnit.SECONDS);
            emitter.get().emit(NOTICE, "ready");
            assertEquals(succeeds ? List.of("first", "my-feature", "last", "ready") : List.of(), calls);
            assertEquals(succeeds ? 1 : 0, ticks.get());
        }
    }

    @Test
    void inFlightTimerCannotSendThroughItsStoppedContext() {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var done = new CompletableFuture<List<String>>();
        var listeners = new AtomicInteger();
        var defaults = new AtomicInteger();
        try (var app = new KernelTestSupport(home, plugin("source"), plugin("observer"))) {
            app.mount("observer", (ctx, ignored) -> {
                ctx.on(NOTICE, value -> listeners.incrementAndGet());
                ctx.on(CLAIM, value -> "claimed-" + listeners.incrementAndGet());
                ctx.on(FILTER, (value, next) -> { listeners.incrementAndGet(); return next.get(); });
            });
            app.mount("source", (ctx, ignored) -> ctx.setTimeout(Duration.ZERO, () -> {
                started.countDown();
                await(release);
                ctx.emit(NOTICE, "late");
                String claim = ctx.bail(CLAIM, "late");
                String filtered = ctx.waterfall(FILTER, "late", () -> String.valueOf(defaults.incrementAndGet()));
                done.complete(java.util.Arrays.asList(claim, filtered));
            }));
            try {
                await(started);
                assertEquals(DISABLED, finish(app.kernel.setEnabled("source", false)).status());
            } finally {
                release.countDown();
            }
            assertEquals(java.util.Arrays.asList(null, null), finish(done));
            assertEquals(0, listeners.get());
            assertEquals(0, defaults.get());
        }
    }

    @Test
    void shutdownWaitsForConcurrentManualCleanup() throws Exception {
        var handle = new AtomicReference<Disposable>();
        var entered = new CountDownLatch(1);
        var released = new CountDownLatch(1);
        var otherEffectClosed = new CountDownLatch(1);
        try (var app = new KernelTestSupport(home, plugin("feature"))) {
            app.mount("feature", (ctx, ignored) -> {
                ctx.effect(() -> otherEffectClosed::countDown);
                handle.set(ctx.effect(() -> () -> {
                    entered.countDown();
                    await(released);
                }));
            });
            var manual = CompletableFuture.runAsync(() -> handle.get().dispose());
            await(entered);
            var shutdown = app.kernel.shutdown();
            try {
                await(otherEffectClosed);
                assertThrows(TimeoutException.class, () -> shutdown.get(100, TimeUnit.MILLISECONDS));
            } finally {
                released.countDown();
            }
            finish(manual);
            finish(shutdown);
        }
    }

    @Test
    void effectCanRequestShutdownAndFinishItsRollback() {
        var captured = new AtomicReference<Context>();
        var stopped = new CountDownLatch(1);
        var cleaned = new AtomicInteger();
        try (var app = new KernelTestSupport(home, plugin("feature"))) {
            app.mount("feature", (ctx, ignored) -> {
                captured.set(ctx);
                ctx.effect(() -> stopped::countDown);
            });
            var acquisition = CompletableFuture.runAsync(() -> captured.get().effect(() -> {
                app.kernel.close();
                await(stopped);
                return cleaned::incrementAndGet;
            }));
            finish(acquisition);
            finish(app.kernel.shutdown());
            assertEquals(1, cleaned.get());
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS), "等待并发测试同步点超时");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }
}
