package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.api.Context;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class WindowMonitorTest {
    private final LinkedBlockingQueue<Runnable> ui = new LinkedBlockingQueue<>();
    private final Context ctx = (Context) Proxy.newProxyInstance(Context.class.getClassLoader(),
            new Class<?>[]{Context.class}, (proxy, method, args) -> {
                if (!method.getName().equals("ui")) {
                    throw new IllegalStateException("只接受界面回调");
                }
                ui.add((Runnable) args[0]);
                return null;
            });

    @Test
    void skipsBacklogAndInvalidatesQueuedSamplesOnStop() throws InterruptedException {
        var fake = new Source();
        var monitor = new WindowMonitor(ctx, () -> fake);
        var events = new ArrayList<ForegroundWindowSource.Sample>();
        try {
            monitor.start((sample, closed) -> events.add(sample));
            Runnable stale = next();
            fake.sample = ForegroundWindowSource.Sample.of(ForegroundWindowSource.Kind.DESKTOP);
            Runnable pending = next();
            stale.run();
            assertTrue(events.isEmpty());
            monitor.stop();
            pending.run();
            assertTrue(events.isEmpty());
        } finally {
            monitor.stop();
        }
    }

    @Test
    void confirmsOnceWhenReturningFromOwnMenuWithoutAnotherVisibleEvent() throws InterruptedException {
        var fake = new Source();
        var monitor = new WindowMonitor(ctx, () -> fake);
        var note = once(fake.file);
        var engine = new ReminderEngine();
        engine.load(List.of(note));
        engine.observe(fake.sample);
        engine.observe(fake.sample);
        var receipts = new ArrayList<Note>();
        try {
            fake.sample = ForegroundWindowSource.Sample.of(ForegroundWindowSource.Kind.IGNORED);
            monitor.confirm(note, () -> receipts.add(engine.displayed(note.id())));
            monitor.start((sample, closed) -> engine.observe(sample));
            next().run();
            next().run();
            assertEquals(List.of(note), engine.visible());
            assertTrue(receipts.isEmpty());

            fake.sample = ForegroundWindowSource.Sample.external(fake.file);
            next().run();
            next().run();
            assertEquals(List.of(note.withStatus(Note.Status.COMPLETED)), receipts);
        } finally {
            monitor.stop();
        }
    }

    @Test
    void newerForegroundSampleInvalidatesAnImmediateCheckWaitingForUi() throws InterruptedException {
        var fake = new Source();
        var monitor = new WindowMonitor(ctx, () -> fake);
        var receipts = new ArrayList<String>();
        try {
            monitor.confirm(once(fake.file), () -> receipts.add("已确认"));
            var delayed = next();
            fake.sample = ForegroundWindowSource.Sample.of(ForegroundWindowSource.Kind.IGNORED);
            monitor.start((sample, closed) -> {});
            var newer = next();
            delayed.run();
            newer.run();
            assertTrue(receipts.isEmpty());
            fake.sample = ForegroundWindowSource.Sample.external(fake.file);
            next().run();
            assertEquals(List.of("已确认"), receipts);
        } finally {
            monitor.stop();
        }
    }

    @Test
    void cancelledOrSupersededPageCannotConsumeAQueuedConfirmation() throws InterruptedException {
        var fake = new Source();
        var monitor = new WindowMonitor(ctx, () -> fake);
        var receipts = new ArrayList<String>();
        try {
            var first = monitor.confirm(once(fake.file), () -> receipts.add("上一页"));
            var stale = next();
            monitor.confirm(once(fake.file), () -> receipts.add("当前页"));
            first.dispose();
            stale.run();
            next().run();
            var hidden = monitor.confirm(once(fake.file), () -> receipts.add("已隐藏"));
            var queued = next();
            hidden.dispose();
            queued.run();
            monitor.confirm(once(fake.file), () -> receipts.add("已停用"));
            var stopped = next();
            monitor.stop();
            stopped.run();
            assertEquals(List.of("当前页"), receipts);
        } finally {
            monitor.stop();
        }
    }

    private Note once(WindowSnapshot file) {
        var rule = new Binding(Binding.Scope.TITLE, file.executable(), "a.cpp", null);
        return new Note(UUID.randomUUID(), rule, "只提示一次", null, Note.Frequency.ONCE, Note.Status.ACTIVE);
    }

    @Test
    void selectionSurvivesOwnMenusAndRechecksVisibleWindow() throws InterruptedException {
        var fake = new Source();
        var monitor = new WindowMonitor(ctx, () -> fake);
        var result = new AtomicReference<WindowMonitor.Choices>();
        try {
            monitor.choices(result::set);
            next().run();
            assertEquals(fake.file, result.get().selected());
            fake.sample = ForegroundWindowSource.Sample.of(ForegroundWindowSource.Kind.IGNORED);
            monitor.choices(result::set);
            next().run();
            assertEquals(fake.file, result.get().selected());
            fake.windows = List.of();
            monitor.choices(result::set);
            next().run();
            assertNull(result.get().selected());
            var closed = new AtomicReference<Set<WindowSnapshot.Identity>>();
            monitor.watch(Set.of(fake.file.identity()));
            monitor.start((sample, gone) -> closed.set(gone));
            next().run();
            assertEquals(Set.of(fake.file.identity()), closed.get());
        } finally {
            monitor.stop();
        }
    }

    private Runnable next() throws InterruptedException {
        var result = ui.poll(5, TimeUnit.SECONDS);
        assertNotNull(result);
        return result;
    }

    private static final class Source implements ForegroundWindowSource {
        private final WindowSnapshot file = new WindowSnapshot(new WindowSnapshot.Identity(123, 4, 10),
                "C:\\app.exe", "a.cpp");
        private volatile Sample sample = Sample.external(file);
        private volatile List<WindowSnapshot> windows = List.of(file);

        @Override public Sample foreground() { return sample; }
        @Override public List<WindowSnapshot> windows() { return windows; }
        @Override public boolean alive(WindowSnapshot.Identity id) { return windows.contains(file); }
    }
}
