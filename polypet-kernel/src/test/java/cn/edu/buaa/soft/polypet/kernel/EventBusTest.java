package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.BailKey;
import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.WaterfallKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.finish;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.plugin;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventBusTest {
    private static final EventKey<String> NOTICE = EventKey.of("test/notice", String.class);
    private static final BailKey<String, Boolean> CLAIM = BailKey.of("test/claim", String.class, Boolean.class);
    private static final WaterfallKey<String, String> FILTER = WaterfallKey.of("test/filter", String.class, String.class);

    @TempDir Path home;
    private KernelTestSupport app;
    private Context emitter;
    private Context first;
    private Context second;

    @BeforeEach
    void mountPlugins() {
        app = new KernelTestSupport(home, plugin("emitter"), plugin("first"), plugin("second"));
        app.mount("emitter", (ctx, config) -> emitter = ctx);
        app.mount("first", (ctx, config) -> first = ctx);
        app.mount("second", (ctx, config) -> second = ctx);
    }

    @AfterEach
    void stopPlugins() {
        app.close();
    }

    @Test
    void emitIsSynchronousOrderedAndIsolatesTheFailingListener() {
        List<String> received = new ArrayList<>();
        var listenerThread = new AtomicReference<Thread>();
        var error = new AssertionError("广播错误");
        Disposable broken = first.on(NOTICE, payload -> {
            received.add("first " + payload);
            throw error;
        });
        second.on(EventKey.of("test/notice", String.class), payload -> {
            listenerThread.set(Thread.currentThread());
            received.add("second " + payload);
        });

        emitter.emit(NOTICE, "hello");
        broken.dispose();
        broken.dispose();
        emitter.emit(NOTICE, null);
        emitter.emit(EventKey.of("test/notice", Integer.class), 42);

        assertEquals(List.of("first hello", "second hello", "second null"), received);
        assertSame(Thread.currentThread(), listenerThread.get());
        assertEquals(List.of("first"), app.errors.stream().map(KernelTestSupport.LoggedError::id).toList());
        assertSame(error, app.errors.getFirst().cause());
    }

    @Test
    void conditionalBroadcastTakesItsSnapshotBeforeCheckingAdmission() {
        var received = new ArrayList<String>();
        first.on(NOTICE, value -> received.add("first " + value));
        assertFalse(emitter.emitIf(NOTICE, "closed", () -> false));
        assertTrue(emitter.emitIf(NOTICE, "old", () -> {
            // 等另一线程注册成功，同时验证执行条件时已释放订阅表的锁。
            finish(CompletableFuture.runAsync(() -> second.on(NOTICE, value -> received.add("second " + value))));
            return true;
        }));
        emitter.emit(NOTICE, "new");
        assertEquals(List.of("first old", "first new", "second new"), received);
    }

    @Test
    void emitSkipsAListenerUnregisteredDuringDispatch() {
        var calls = new AtomicInteger();
        var next = new AtomicReference<Disposable>();
        first.on(NOTICE, payload -> next.get().dispose());
        next.set(second.on(NOTICE, payload -> calls.incrementAndGet()));

        emitter.emit(NOTICE, "hello");

        assertEquals(0, calls.get());
    }

    @Test
    void bailSkipsFailuresAndUsesTheFirstNonNullResult() {
        List<String> received = new ArrayList<>();
        assertNull(emitter.bail(CLAIM, "hello"));
        first.on(CLAIM, payload -> { throw new IllegalStateException("认领失败"); });
        first.on(CLAIM, payload -> {
            received.add("skip");
            return null;
        });
        second.on(CLAIM, payload -> {
            received.add(payload);
            return Boolean.FALSE;
        });
        second.on(CLAIM, payload -> {
            received.add("unreachable");
            return Boolean.TRUE;
        });

        assertEquals(Boolean.FALSE, emitter.bail(CLAIM, "claimed"));
        assertEquals(List.of("skip", "claimed"), received);
        assertEquals(List.of("first"), app.errors.stream().map(KernelTestSupport.LoggedError::id).toList());
    }

    @Test
    void waterfallDefaultKeepsEmitterCleanupWithoutListeners() {
        assertDefaultCleansUpOnEmitterStop();
    }

    @Test
    void waterfallDefaultKeepsEmitterCleanupThroughNext() {
        first.on(FILTER, (payload, next) -> next.get());
        assertDefaultCleansUpOnEmitterStop();
    }

    @Test
    void waterfallDefaultKeepsEmitterCleanupAfterListenerFailsBeforeNext() {
        var error = new IllegalStateException("监听器在 next 前失败");
        first.on(FILTER, (payload, next) -> { throw error; });
        assertDefaultCleansUpOnEmitterStop();
        assertEquals(1, app.errors.size());
        assertEquals("first", app.errors.getFirst().id());
        assertSame(error, app.errors.getFirst().cause());
    }

    private void assertDefaultCleansUpOnEmitterStop() {
        var lastCalls = new AtomicInteger();
        var cleanupRuns = new AtomicInteger();
        emitter.effect(() -> () -> emitter.waterfall(FILTER, "停用", () -> {
            lastCalls.incrementAndGet();
            emitter.ui(cleanupRuns::incrementAndGet);
            return "完成";
        }));
        finish(app.kernel.setEnabled("emitter", false));
        app.drainUi();
        assertEquals(1, lastCalls.get());
        assertEquals(1, cleanupRuns.get());
    }

    @Test
    void waterfallDefaultKeepsOrdinaryEmitterContextInsideListenerDisposal() {
        var lastCalls = new AtomicInteger();
        var refreshRuns = new AtomicInteger();
        var cleanupRuns = new AtomicInteger();
        var failure = new IllegalStateException("末端回调失败");
        first.on(FILTER, (payload, next) -> {
            first.effect(() -> () -> {
                assertSame(failure, assertThrows(IllegalStateException.class, next::get));
                first.ui(cleanupRuns::incrementAndGet);
            }).dispose();
            return next.get();
        });

        assertSame(failure, assertThrows(IllegalStateException.class, () -> emitter.waterfall(FILTER, "刷新", () -> {
            lastCalls.incrementAndGet();
            emitter.ui(refreshRuns::incrementAndGet);
            throw failure;
        })));
        finish(app.kernel.setEnabled("emitter", false));
        finish(app.kernel.setEnabled("first", false));
        app.drainUi();
        assertEquals(1, lastCalls.get());
        assertEquals(0, refreshRuns.get());
        assertEquals(1, cleanupRuns.get());
        assertTrue(app.errors.isEmpty());
    }

    @Test
    void waterfallShortCircuitSkipsRemainingListenersAndDefault() {
        var downstream = new AtomicInteger();
        first.on(FILTER, (payload, next) -> payload);
        second.on(FILTER, (payload, next) -> Integer.toString(downstream.incrementAndGet()));

        assertEquals("short", emitter.waterfall(FILTER, "short", () -> Integer.toString(downstream.incrementAndGet())));
        assertEquals(0, downstream.get());
    }

    @Test
    void waterfallCachesNullAndPreservesTheMiddlewareOrder() {
        var lastCalls = new AtomicInteger();
        List<String> order = new ArrayList<>();
        first.on(FILTER, (payload, next) -> {
            order.add("first-before");
            assertNull(next.get());
            assertNull(next.get());
            order.add("first-after");
            return payload;
        });
        second.on(FILTER, (payload, next) -> {
            order.add("second");
            return next.get();
        });

        assertEquals("hello", emitter.waterfall(FILTER, "hello", () -> {
            order.add("last");
            lastCalls.incrementAndGet();
            return null;
        }));
        assertEquals(List.of("first-before", "second", "last", "first-after"), order);
        assertEquals(1, lastCalls.get());
        assertTrue(app.errors.isEmpty());
    }

    @Test
    void waterfallRecoversFromFailuresBeforeAndAfterNextWithoutRepeatingIt() {
        var before = new IllegalStateException("next 前失败");
        var after = new IllegalArgumentException("next 后失败");
        var lastCalls = new AtomicInteger();
        first.on(FILTER, (payload, next) -> { throw before; });
        second.on(FILTER, (payload, next) -> {
            next.get();
            throw after;
        });

        assertEquals("1", emitter.waterfall(FILTER, "hello", () -> Integer.toString(lastCalls.incrementAndGet())));
        assertEquals(1, lastCalls.get());
        assertEquals(List.of(before, after), app.errors.stream().map(KernelTestSupport.LoggedError::cause).toList());
    }

    @Test
    void waterfallRethrowsTheSameDefaultFailureWithoutBlamingListeners() {
        var error = new IllegalStateException("默认处理失败");
        var lastCalls = new AtomicInteger();
        first.on(FILTER, (payload, next) -> {
            assertSame(error, assertThrows(IllegalStateException.class, next::get));
            return next.get();
        });
        second.on(FILTER, (payload, next) -> next.get());

        assertSame(error, assertThrows(IllegalStateException.class, () -> emitter.waterfall(FILTER, "hello", () -> {
            lastCalls.incrementAndGet();
            throw error;
        })));
        assertEquals(1, lastCalls.get());
        assertTrue(app.errors.isEmpty());
    }

    @Test
    void waterfallDoesNotHideTheDefaultFailureWhenAnInterceptorCatchesIt() {
        var error = new IllegalStateException("默认处理失败");
        first.on(FILTER, (payload, next) -> {
            assertSame(error, assertThrows(IllegalStateException.class, next::get));
            return "fallback";
        });

        assertSame(error, assertThrows(IllegalStateException.class, () -> emitter.waterfall(FILTER, "hello", () -> {
            throw error;
        })));
        assertTrue(app.errors.isEmpty());
    }
}
