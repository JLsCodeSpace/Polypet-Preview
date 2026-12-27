package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.finish;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.plugin;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextEnvironmentTest {
    @TempDir Path home;

    @Test
    void dataDirectoriesAreCreatedLazilyAndAreDistinctForInstancesOfTheSamePlugin() throws Exception {
        var first = new AtomicReference<Context>();
        var second = new AtomicReference<Context>();
        try (var app = new KernelTestSupport(home, plugin("demo"))) {
            app.mount("demo", (ctx, config) -> first.set(ctx));
            var config = new KernelTestSupport.ActionConfig((ctx, ignored) -> second.set(ctx));
            finish(app.kernel.mount(new KernelEntry("demo-2", "demo", config, true)));
            assertFalse(Files.exists(home.resolve("data")));
            assertEquals(home.resolve("data/demo"), first.get().dataDir());
            Files.createFile(home.resolve("data/demo-2"));
            assertThrows(UncheckedIOException.class, () -> second.get().dataDir());
            Files.delete(home.resolve("data/demo-2"));
            assertEquals(home.resolve("data/demo-2"), second.get().dataDir());
            assertNotEquals(first.get().dataDir(), second.get().dataDir());
            assertThrows(IllegalArgumentException.class, () -> new KernelEntry("../outside", "demo", null, true));
        }
    }

    @Test
    void timersUseTheirOwnThreadAndGiveUsableCancellationHandles() {
        var captured = new AtomicReference<Context>();
        var applyThread = new AtomicReference<Thread>();
        try (var app = new KernelTestSupport(home, plugin("demo"))) {
            app.mount("demo", (ctx, config) -> {
                captured.set(ctx);
                applyThread.set(Thread.currentThread());
            });
            Context ctx = captured.get();
            var timeout = new CompletableFuture<Thread>();
            Disposable once = ctx.setTimeout(Duration.ZERO, () -> timeout.complete(Thread.currentThread()));
            var interval = new CompletableFuture<Thread>();
            Disposable repeating = ctx.setInterval(Duration.ofMillis(10), () -> interval.complete(Thread.currentThread()));
            Thread timerThread = finish(timeout);
            assertNotSame(applyThread.get(), timerThread);
            assertNotSame(Thread.currentThread(), timerThread);
            assertSame(timerThread, finish(interval));
            once.dispose();
            repeating.dispose();
            repeating.dispose();
            assertThrows(IllegalArgumentException.class, () -> ctx.setTimeout(Duration.ofNanos(-1), () -> {}));
            assertThrows(IllegalArgumentException.class, () -> ctx.setInterval(Duration.ZERO, () -> {}));
        }
    }

    @Test
    void disablingTheEntryRemovesTimersFromTheExecutorQueue() {
        var ran = new AtomicInteger();
        var cancelled = new AtomicReference<Disposable>();
        try (var app = new KernelTestSupport(home, plugin("demo"))) {
            app.mount("demo", (ctx, config) -> {
                cancelled.set(ctx.setTimeout(Duration.ofDays(1), ran::incrementAndGet));
                ctx.setInterval(Duration.ofDays(1), ran::incrementAndGet);
                ctx.setTimeout(Duration.ofSeconds(Long.MAX_VALUE), ran::incrementAndGet);
            });
            assertEquals(3, app.kernel.timers().getQueue().size());
            cancelled.get().dispose();
            assertEquals(2, app.kernel.timers().getQueue().size());
            finish(app.kernel.setEnabled("demo", false));
            assertTrue(app.kernel.timers().getQueue().isEmpty());
            assertEquals(0, ran.get());
        }
    }
}
