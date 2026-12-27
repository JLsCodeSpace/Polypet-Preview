package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.BailKey;
import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.WaterfallKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.ACTIVE;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.DISABLED;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.PENDING;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.finish;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.plugin;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextEffectsTest {
    private static final ServiceKey<String> FEED = ServiceKey.of("feed", String.class);
    private static final ServiceKey<Menu> MENU = ServiceKey.of("menu", Menu.class);
    private static final EventKey<String> NOTICE = EventKey.of("test/notice", String.class);
    @TempDir Path home;

    @Test
    void manualDisposalIsIdempotentAndRemainingEffectsUnwindInReverseOrder() {
        List<String> order = new CopyOnWriteArrayList<>();
        var cleanupError = new IllegalStateException("撤销中出错");
        var manual = new AtomicReference<Disposable>();
        try (var app = new KernelTestSupport(home, plugin("test"))) {
            assertEquals(ACTIVE, app.mount("test", (ctx, config) -> {
                ctx.effect(() -> () -> order.add("first"));
                manual.set(ctx.effect(() -> () -> order.add("manual")));
                ctx.effect(() -> () -> {
                    order.add("broken");
                    throw cleanupError;
                });
                Disposable tracked = () -> order.add("tracked");
                assertSame(tracked, ctx.track(tracked));
            }).status());

            manual.get().dispose();
            manual.get().dispose();
            finish(app.kernel.setEnabled("test", false));

            assertEquals(List.of("manual", "tracked", "broken", "first"), order);
            assertEquals(1, app.errors.size());
            assertSame(cleanupError, app.errors.getFirst().cause());
        }
    }

    @Test
    void effectCreationFailureKeepsItsCauseAndDoesNotChangeOtherRegistrations() {
        var captured = new AtomicReference<Context>();
        var stopped = new AtomicInteger();
        var cause = new IOException("资源打开失败");
        try (var app = new KernelTestSupport(home, plugin("test"))) {
            app.mount("test", (ctx, config) -> {
                captured.set(ctx);
                ctx.effect(() -> stopped::incrementAndGet);
            });
            Context ctx = captured.get();
            var error = assertThrows(IllegalStateException.class, () -> ctx.effect(() -> { throw cause; }));
            assertSame(cause, error.getCause());
            assertThrows(IllegalStateException.class, () -> ctx.effect(() -> null));
            finish(app.kernel.setEnabled("test", false));
            assertEquals(1, stopped.get());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cleanupUiRunsEvenIfTheEntryStopsBeforeTheQueueDrains(boolean manuallyDisposed) {
        var opens = new AtomicInteger();
        var closes = new AtomicInteger();
        var captured = new AtomicReference<Context>();
        var cleanup = new AtomicReference<Disposable>();
        try (var app = new KernelTestSupport(home, plugin("window"))) {
            app.mount("window", (ctx, config) -> {
                captured.set(ctx);
                cleanup.set(ctx.effect(() -> {
                    ctx.ui(opens::incrementAndGet);
                    return () -> ctx.ui(closes::incrementAndGet);
                }));
            });
            if (manuallyDisposed) {
                app.drainUi();
                cleanup.get().dispose();
            }
            finish(app.kernel.setEnabled("window", false));
            captured.get().ui(opens::incrementAndGet);
            app.drainUi();

            assertEquals(manuallyDisposed ? 1 : 0, opens.get());
            assertEquals(1, closes.get());
            assertTrue(app.errors.isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void trackedMenuCleanupRunsWhenBothPluginsStopBeforeTheUiQueueDrains(boolean stopTrayFirst) {
        var removes = new AtomicInteger();
        try (var app = new KernelTestSupport(home, plugin("tray"), plugin("center", List.of("menu"), List.of()))) {
            app.mount("tray", (ctx, config) -> ctx.provide(MENU, () -> () -> ctx.ui(removes::incrementAndGet)));
            assertEquals(ACTIVE, app.mount("center", (ctx, config) -> ctx.track(ctx.get(MENU).add())).status());

            if (!stopTrayFirst) {
                finish(app.kernel.setEnabled("center", false));
            }
            finish(app.kernel.setEnabled("tray", false));
            assertEquals(stopTrayFirst ? PENDING : DISABLED, app.entry("center").status());
            assertEquals(0, removes.get());
            app.drainUi();

            assertEquals(1, removes.get());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void broadcastListenerDuringCleanupSubmitsOrdinaryUi(boolean listenerThrows) {
        verifyListenerBoundary((ctx, action) -> ctx.on(NOTICE, ignored -> action.run()),
                ctx -> ctx.emit(NOTICE, "停用"), listenerThrows);
    }

    @Test
    void bailListenerDuringCleanupSubmitsOrdinaryUi() {
        var claim = BailKey.of("test/claim", String.class, Boolean.class);
        verifyListenerBoundary((ctx, action) -> ctx.on(claim, ignored -> {
            action.run();
            return true;
        }), ctx -> ctx.bail(claim, "停用"), false);
    }

    @Test
    void waterfallListenerDuringCleanupSubmitsOrdinaryUi() {
        var filter = WaterfallKey.of("test/filter", String.class, Boolean.class);
        verifyListenerBoundary((ctx, action) -> ctx.on(filter, (ignored, next) -> {
            action.run();
            return next.get();
        }), ctx -> ctx.waterfall(filter, "停用", () -> true), false);
    }

    private void verifyListenerBoundary(BiConsumer<Context, Runnable> subscribe, Consumer<Context> dispatch,
                                        boolean listenerThrows) {
        var before = new AtomicInteger();
        var after = new AtomicInteger();
        var nestedCleanup = new AtomicInteger();
        var refresh = new AtomicInteger();
        var error = new IllegalStateException("监听器故障");
        try (var app = new KernelTestSupport(home, plugin("sender"), plugin("observer"))) {
            app.mount("sender", (ctx, config) -> ctx.effect(() -> () -> {
                ctx.ui(before::incrementAndGet);
                dispatch.accept(ctx);
                ctx.ui(after::incrementAndGet);
            }));
            app.mount("observer", (ctx, config) -> subscribe.accept(ctx, () -> {
                Disposable handle = ctx.effect(() -> () -> ctx.ui(nestedCleanup::incrementAndGet));
                handle.dispose();
                ctx.ui(refresh::incrementAndGet);
                if (listenerThrows) {
                    throw error;
                }
            }));
            finish(app.kernel.setEnabled("sender", false));
            finish(app.kernel.setEnabled("observer", false));
            app.drainUi();

            assertEquals(1, before.get());
            assertEquals(0, refresh.get());
            assertEquals(1, after.get());
            assertEquals(1, nestedCleanup.get());
            assertEquals(listenerThrows ? List.of(error) : List.of(),
                    app.errors.stream().map(KernelTestSupport.LoggedError::cause).toList());
        }
    }

    @Test
    void cleanupFlagDoesNotTransferToAnotherThread() {
        var runs = new AtomicInteger();
        try (var app = new KernelTestSupport(home, plugin("window"))) {
            app.mount("window", (ctx, config) -> ctx.effect(() -> () -> {
                finish(CompletableFuture.runAsync(() -> ctx.ui(() -> runs.addAndGet(100))));
                ctx.ui(runs::incrementAndGet);
            }));
            finish(app.kernel.setEnabled("window", false));
            app.drainUi();
            assertEquals(1, runs.get());
            assertTrue(app.errors.isEmpty());
        }
    }

    @Test
    void stoppedContextsRejectNewRegistrationsAndDisposeAnEffectRacingWithShutdown() throws Exception {
        var captured = new AtomicReference<Context>();
        var acquired = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var cleaned = new AtomicInteger();
        var ran = new AtomicInteger();
        try (var app = new KernelTestSupport(home, plugin("provider"), plugin("user", List.of("feed"), List.of()))) {
            app.mount("provider", (ctx, config) -> captured.set(ctx));
            Context old = captured.get();
            var pendingEffect = CompletableFuture.supplyAsync(() -> old.effect(() -> {
                acquired.countDown();
                if (!release.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("等待测试释放资源超时");
                }
                return cleaned::incrementAndGet;
            }));
            try {
                assertTrue(acquired.await(5, TimeUnit.SECONDS));
                finish(app.kernel.setEnabled("provider", false));
                finish(app.kernel.setEnabled("provider", true));
            } finally {
                release.countDown();
            }
            finish(pendingEffect).dispose();
            old.provide(FEED, "过期").dispose();
            old.on(NOTICE, ignored -> ran.incrementAndGet());
            old.setTimeout(Duration.ZERO, ran::incrementAndGet);
            old.plugin((ctx, ignored) -> ran.incrementAndGet(), null).dispose();
            var tracked = (Disposable) cleaned::incrementAndGet;
            assertSame(tracked, old.track(tracked));
            captured.get().emit(NOTICE, "新一轮启动");

            assertEquals(PENDING, app.mount("user", (ctx, config) -> ran.incrementAndGet()).status());
            assertEquals(2, cleaned.get());
            assertEquals(0, ran.get());
        }
    }

    @Test
    void childPluginsInheritServicesAndAreReleasedBeforeParentEffects() {
        List<String> cleanup = new CopyOnWriteArrayList<>();
        var error = new IllegalStateException("子插件启动失败");
        try (var app = new KernelTestSupport(home, plugin("feed"), plugin("parent", List.of("feed"), List.of()))) {
            app.mount("feed", (ctx, config) -> ctx.provide(FEED, "服务"));
            assertEquals(ACTIVE, app.mount("parent", (ctx, config) -> {
                ctx.effect(() -> () -> cleanup.add("父插件"));
                ctx.plugin((child, ignored) -> {
                    String service = child.get(FEED);
                    child.effect(() -> () -> cleanup.add("子插件一 " + service));
                }, null);
                ctx.plugin((child, ignored) -> {
                    child.effect(() -> () -> cleanup.add("故障子插件"));
                    throw error;
                }, null);
                ctx.plugin((child, ignored) -> child.effect(() -> () -> cleanup.add("子插件三")), null);
                ctx.effect(() -> () -> cleanup.add("父插件最后注册"));
            }).status());
            assertEquals(List.of("故障子插件"), cleanup);
            assertEquals("parent/2", app.errors.getFirst().id());
            assertSame(error, app.errors.getFirst().cause());

            finish(app.kernel.setEnabled("parent", false));
            assertEquals(List.of("故障子插件", "子插件三", "子插件一 服务", "父插件最后注册", "父插件"), cleanup);
        }
    }
    private interface Menu {
        Disposable add();
    }
}
