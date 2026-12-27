package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.service.input.InputSignal;
import cn.edu.buaa.soft.polypet.plugin.inputwindows.SyntheticWindowsInput;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static cn.edu.buaa.soft.polypet.api.service.input.InputSource.*;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.*;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.finish;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.plugin;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class WindowsInputLifecycleTest {
    private static final Instant OLD = Instant.EPOCH;
    private static final Instant NEW = OLD.plusSeconds(1);
    @TempDir Path home;
    private KernelTestSupport app;
    private Context observer;
    private SyntheticWindowsInput input;

    @BeforeEach
    void start() {
        app = new KernelTestSupport(home, plugin("observer"), plugin("input"));
        app.mount("observer", (ctx, config) -> observer = ctx);
        assertEquals(ACTIVE, app.mount("input", (ctx, config) -> {
            input = new SyntheticWindowsInput();
            input.start(ctx);
        }).status());
    }

    @AfterEach
    void stop() {
        app.close();
        assertTrue(app.errors.isEmpty(), "输入回调或撤销发生错误");
    }

    @Test
    void nullFilterDropsItsPairAndTheDispatchThreadProcessesTheNextStroke() throws Exception {
        var received = recordEvents();
        var filters = new AtomicInteger();
        observer.on(FILTER, (signal, next) -> filters.incrementAndGet() == 1 ? null : next.get());

        input.stroke(OLD);
        input.stroke(NEW);

        assertNewPair(received);
        assertEquals(2, filters.get());
    }

    @Test
    void revocationWinsWhileTheOldFilterIsRunning() throws Exception {
        var received = recordEvents();
        var entered = new CompletableFuture<Thread>();
        var resume = new CountDownLatch(1);
        observer.on(FILTER, (signal, next) -> {
            if (entered.complete(Thread.currentThread())) awaitResume(resume);
            return next.get();
        });

        input.stroke(OLD);
        Thread oldWorker = finish(entered);
        try {
            restart();
            input.stroke(NEW);
            assertNewPair(received);
        } finally {
            resume.countDown();
        }
        assertTrue(oldWorker.join(Duration.ofSeconds(5)));
        assertNull(received.poll(), "旧过滤回调返回后发送了事件");
    }

    static List<EventKey<InputSignal>> inputEvents() {
        return List.of(TAP, RELEASE);
    }

    @ParameterizedTest
    @MethodSource("inputEvents")
    void admittedBroadcastFinishesWithItsOriginalListeners(EventKey<InputSignal> key) throws Exception {
        var entered = new CompletableFuture<Thread>();
        var resume = new CountDownLatch(1);
        observer.on(key, signal -> {
            if (entered.complete(Thread.currentThread())) awaitResume(resume);
        });
        var originalListeners = recordEvents();
        input.stroke(OLD);
        Thread oldWorker = finish(entered);
        BlockingQueue<Delivery> registeredAfterRestart;
        try {
            restart();
            registeredAfterRestart = recordEvents();
        } finally {
            resume.countDown();
        }
        assertTrue(oldWorker.join(Duration.ofSeconds(5)));
        assertEquals(new Delivery(TAP.name(), 1, OLD), originalListeners.poll());
        if (key == RELEASE) {
            assertEquals(new Delivery(RELEASE.name(), 0, OLD), originalListeners.poll());
        }
        assertNull(originalListeners.poll());
        assertNull(registeredAfterRestart.poll(), "重新启用后注册的监听器收到了旧事件");
        input.stroke(NEW);
        assertNewPair(registeredAfterRestart);
    }

    @Test
    void shutdownWithAnEmptyQueueStopsTheWorker() throws Exception {
        var worker = new CompletableFuture<Thread>();
        observer.on(RELEASE, signal -> worker.complete(Thread.currentThread()));
        input.stroke(OLD);
        Thread dispatch = finish(worker);
        app.close();
        assertTrue(dispatch.join(Duration.ofSeconds(5)));
    }

    private void restart() {
        assertEquals(DISABLED, finish(app.kernel.setEnabled("input", false)).status());
        assertEquals(ACTIVE, finish(app.kernel.setEnabled("input", true)).status());
    }

    private static void awaitResume(CountDownLatch resume) {
        try {
            if (!resume.await(12, SECONDS)) throw new AssertionError("回调等待恢复超时");
        } catch (InterruptedException error) {
            throw new AssertionError("输入回调被中断", error);
        }
    }

    private BlockingQueue<Delivery> recordEvents() {
        var events = new LinkedBlockingQueue<Delivery>();
        for (var key : inputEvents()) {
            observer.on(key, signal -> events.add(new Delivery(key.name(), signal.held(), signal.time())));
        }
        return events;
    }

    private static void assertNewPair(BlockingQueue<Delivery> events) throws InterruptedException {
        assertEquals(new Delivery(TAP.name(), 1, NEW), events.poll(5, SECONDS));
        assertEquals(new Delivery(RELEASE.name(), 0, NEW), events.poll(5, SECONDS));
        assertNull(events.poll());
    }

    private record Delivery(String event, int held, Instant time) {}
}
