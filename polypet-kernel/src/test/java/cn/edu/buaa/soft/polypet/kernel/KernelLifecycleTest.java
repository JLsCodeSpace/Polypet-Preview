package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.ACTIVE;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.DISABLED;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.FAILED;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.PENDING;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.finish;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.plugin;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KernelLifecycleTest {
    private static final ServiceKey<String> FEED = ServiceKey.of("feed", String.class);
    private static final ServiceKey<String> BRIDGE = ServiceKey.of("bridge", String.class);
    private static final EventKey<String> NOTICE = EventKey.of("test/notice", String.class);
    @TempDir Path home;

    @Test
    void requiredDependenciesCascadeAndConsumersReleaseBeforeProducers() {
        List<String> cleaned = new CopyOnWriteArrayList<>();
        try (var app = new KernelTestSupport(home,
                plugin("leaf", List.of("bridge"), List.of()),
                plugin("bridge", List.of("feed"), List.of()), plugin("feed"))) {
            assertEquals(PENDING, app.mount("leaf", (ctx, config) ->
                    ctx.effect(() -> () -> cleaned.add("leaf " + ctx.get(BRIDGE)))).status());
            assertEquals(PENDING, app.mount("bridge", (ctx, config) -> {
                ctx.effect(() -> () -> cleaned.add("bridge " + ctx.get(FEED)));
                ctx.provide(BRIDGE, ctx.get(FEED));
            }).status());

            assertEquals(ACTIVE, app.mount("feed", (ctx, config) -> {
                ctx.effect(() -> () -> cleaned.add("feed"));
                ctx.provide(FEED, "v1");
            }).status());
            assertTrue(app.kernel.entries().stream().allMatch(entry -> entry.status() == ACTIVE));
            finish(app.kernel.setEnabled("feed", false));

            assertEquals(List.of("leaf v1", "bridge v1", "feed"), cleaned);
            assertEquals(List.of("bridge"), app.entry("leaf").missingServices());
            assertEquals(List.of("feed"), app.entry("bridge").missingServices());
            finish(app.kernel.setEnabled("feed", true));
            assertTrue(app.kernel.entries().stream().allMatch(entry -> entry.status() == ACTIVE));
        }
    }

    @Test
    void optionalServicesRebindOnAppearanceWithdrawalAndReplacement() {
        List<String> seen = new CopyOnWriteArrayList<>();
        var cleanup = new AtomicInteger();
        var provider = new AtomicReference<Context>();
        var registration = new AtomicReference<Disposable>();
        try (var app = new KernelTestSupport(home, plugin("observer", List.of(), List.of("feed")), plugin("feed"))) {
            app.mount("feed", (ctx, config) -> provider.set(ctx));
            assertEquals(ACTIVE, app.mount("observer", (ctx, config) -> {
                assertThrows(IllegalStateException.class, () -> ctx.get(FEED));
                assertThrows(IllegalStateException.class, () -> ctx.find(BRIDGE));
                seen.add(ctx.find(FEED).orElse("缺失"));
                ctx.effect(() -> cleanup::incrementAndGet);
            }).status());

            Disposable host = finish(app.kernel.provideHostService(FEED, "宿主"));
            assertEquals(List.of("缺失", "宿主"), seen);
            host.dispose();
            finish(app.kernel.setEnabled("observer", true));
            assertEquals(List.of("缺失", "宿主", "缺失"), seen);

            registration.set(provider.get().provide(FEED, "插件"));
            finish(app.kernel.setEnabled("observer", true));
            assertEquals(List.of("缺失", "宿主", "缺失", "插件"), seen);
            finish(app.kernel.setEnabled("feed", false));
            assertEquals(List.of("缺失", "宿主", "缺失", "插件", "缺失"), seen);
            registration.get().dispose();
            assertEquals(4, cleanup.get());
        }
    }

    @Test
    void startupFailureRollsBackEffectsBeforeAnyConsumerStarts() {
        var observer = new AtomicReference<Context>();
        var received = new AtomicInteger();
        var cleaned = new AtomicInteger();
        var starts = new AtomicInteger();
        var attempts = new AtomicInteger();
        var error = new IllegalStateException("配置无效");
        List<EntryInfo> notices = new CopyOnWriteArrayList<>();
        try (var app = new KernelTestSupport(home, plugin("observer"), plugin("feed"),
                plugin("user", List.of("feed"), List.of()))) {
            app.mount("observer", (ctx, config) -> {
                observer.set(ctx);
                ctx.on(LoaderService.CHANGED, notices::add);
                ctx.on(NOTICE, ignored -> received.incrementAndGet());
            });
            app.mount("user", (ctx, config) -> starts.incrementAndGet());
            EntryInfo failed = app.mount("feed", (ctx, config) -> {
                ctx.effect(() -> cleaned::incrementAndGet);
                ctx.on(NOTICE, ignored -> received.addAndGet(100));
                ctx.provide(FEED, "feed");
                if (attempts.getAndIncrement() == 0) {
                    throw error;
                }
            });

            assertEquals(FAILED, failed.status());
            assertTrue(failed.failureReason().contains("配置无效"));
            assertEquals(PENDING, app.entry("user").status());
            assertEquals(0, starts.get());
            assertEquals(1, cleaned.get());
            assertEquals(1, app.errors.size());
            assertEquals("feed", app.errors.getFirst().id());
            assertEquals("1.0.0", app.errors.getFirst().version());
            assertSame(error, app.errors.getFirst().cause());
            assertTrue(notices.contains(failed));

            observer.get().emit(NOTICE, "hello");
            assertEquals(1, received.get());
            finish(app.kernel.setEnabled("feed", false));
            finish(app.kernel.setEnabled("feed", true));
            assertEquals(ACTIVE, app.entry("user").status());
            assertEquals(1, starts.get());
        }
    }

    @Test
    void repeatedCallbackErrorsPublishFailedOnTheLifecycleThreadAndCascade() {
        var emitter = new AtomicReference<Context>();
        var healthy = new AtomicInteger();
        var applyThread = new AtomicReference<Thread>();
        var notificationThread = new AtomicReference<Thread>();
        var notification = new AtomicReference<EntryInfo>();
        var error = new IllegalStateException("回调失败");
        try (var app = new KernelTestSupport(home, plugin("emitter"), plugin("feed"),
                plugin("user", List.of("feed"), List.of()))) {
            app.mount("emitter", (ctx, config) -> {
                emitter.set(ctx);
                applyThread.set(Thread.currentThread());
                ctx.on(NOTICE, ignored -> healthy.incrementAndGet());
                ctx.on(LoaderService.CHANGED, entry -> {
                    if (entry.status() == FAILED) {
                        notification.set(entry);
                        notificationThread.set(Thread.currentThread());
                    }
                });
            });
            app.mount("user", (ctx, config) -> ctx.get(FEED));
            app.mount("feed", (ctx, config) -> {
                ctx.provide(FEED, "feed");
                ctx.on(NOTICE, ignored -> { throw error; });
            });

            emitter.get().emit(NOTICE, "1");
            emitter.get().emit(NOTICE, "2");
            assertEquals(ACTIVE, finish(app.kernel.setEnabled("feed", true)).status());
            emitter.get().emit(NOTICE, "3");
            EntryInfo failed = finish(app.kernel.setEnabled("feed", true));

            assertEquals(FAILED, failed.status());
            assertEquals(failed, notification.get());
            assertSame(applyThread.get(), notificationThread.get());
            assertEquals(PENDING, app.entry("user").status());
            assertEquals(ACTIVE, app.entry("emitter").status());
            assertEquals(3, app.errors.size());
            assertTrue(app.errors.stream().allMatch(log -> log.id().equals("feed") && log.cause() == error));
            emitter.get().emit(NOTICE, "4");
            assertEquals(4, healthy.get());
            assertEquals(3, app.errors.size());
        }
    }

    @Test
    void rapidChangesAreSerializedAndEssentialAndDuplicateEntriesAreRejected() {
        var starts = new AtomicInteger();
        var stops = new AtomicInteger();
        var info = new PackageInfo("essential", "必需", "1.0.0", PackageCategory.FEATURE);
        var essential = new PluginSource.Definition("essential", info, "", true, List.of(), List.of());
        try (var app = new KernelTestSupport(home, plugin("test"), essential)) {
            var spec = new KernelEntry("test", "test", new KernelTestSupport.ActionConfig((ctx, config) -> {
                starts.incrementAndGet();
                ctx.effect(() -> stops::incrementAndGet);
            }), false);
            assertEquals(DISABLED, finish(app.kernel.mount(spec)).status());
            assertInstanceOf(IllegalArgumentException.class,
                    assertThrows(CompletionException.class, () -> finish(app.kernel.mount(spec))).getCause());
            assertThrows(IllegalArgumentException.class, () -> app.kernel.setEnabled("unknown", true));
            var disabledEssential = new KernelEntry("essential", "essential", null, false);
            assertInstanceOf(IllegalStateException.class,
                    assertThrows(CompletionException.class, () -> finish(app.kernel.mount(disabledEssential))).getCause());
            assertEquals(ACTIVE, app.mount("essential", (ctx, config) -> {}).status());
            assertThrows(IllegalStateException.class, () -> app.kernel.setEnabled("essential", false));
            assertInstanceOf(IllegalStateException.class,
                    assertThrows(CompletionException.class, () -> finish(app.kernel.unmount("essential"))).getCause());
            assertEquals(ACTIVE, app.entry("essential").status());

            var start = app.kernel.setEnabled("test", true);
            var stop = app.kernel.setEnabled("test", false);
            var restart = app.kernel.setEnabled("test", true);
            assertEquals(ACTIVE, finish(start).status());
            assertEquals(DISABLED, finish(stop).status());
            assertEquals(ACTIVE, finish(restart).status());
            finish(app.kernel.setEnabled("test", true));
            assertEquals(2, starts.get());
            assertEquals(1, stops.get());
            finish(app.kernel.unmount("test"));
            assertEquals(2, stops.get());
            assertFalse(app.kernel.entries().stream().anyMatch(entry -> entry.id().equals("test")));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void missingPluginStaysInMountOrderAndCanBeRetried(boolean enabled) {
        var definitions = new ConcurrentHashMap<>(Map.of("available", plugin("available")));
        var source = new PluginSource() {
            @Override
            public Definition describe(String pluginId) {
                Definition definition = definitions.get(pluginId);
                if (definition == null) {
                    throw new IllegalArgumentException("没有这个插件：" + pluginId);
                }
                return definition;
            }

            @Override
            public Plugin<?> instantiate(String pluginId) {
                return new KernelTestSupport.ActionPlugin();
            }
        };
        List<EntryInfo> changes = new CopyOnWriteArrayList<>();
        try (var app = new KernelTestSupport(home, source)) {
            EntryInfo available = app.mount("available", (ctx, config) -> {
                ctx.provide(FEED, "已就绪");
                ctx.on(LoaderService.CHANGED, changes::add);
            });
            assertEquals(ACTIVE, available.status());
            var config = new KernelTestSupport.ActionConfig((ctx, ignored) -> assertEquals("已就绪", ctx.get(FEED)));
            var entry = new KernelEntry("missing-entry", "late-plugin", config, enabled);
            var failed = new EntryInfo("missing-entry", "late-plugin", "", "", false, FAILED, List.of(),
                    "找不到插件 late-plugin");
            var disabled = new EntryInfo("missing-entry", "late-plugin", "", "", false, DISABLED, List.of(), "");
            EntryInfo initial = enabled ? failed : disabled;

            assertEquals(initial, finish(app.kernel.mount(entry)));
            assertEquals(List.of(available, initial), app.kernel.entries());
            assertEquals(initial, changes.getLast());
            assertEquals(disabled, finish(app.kernel.setEnabled(entry.id(), false)));
            assertEquals(failed, finish(app.kernel.setEnabled(entry.id(), true)));

            finish(app.kernel.setEnabled(entry.id(), false));
            definitions.put("late-plugin", plugin("late-plugin", List.of(FEED.name()), List.of()));
            EntryInfo recovered = finish(app.kernel.setEnabled(entry.id(), true));
            assertEquals(ACTIVE, recovered.status());
            assertEquals("late-plugin", recovered.packageId());
            assertEquals(List.of(available, recovered), app.kernel.entries());
        }
    }

    @Test
    void cyclicOptionalDependenciesFailInsteadOfRestartingIndefinitely() {
        try (var app = new KernelTestSupport(home, plugin("feed", List.of(), List.of("feed")), plugin("healthy"))) {
            EntryInfo result = app.mount("feed", (ctx, config) -> ctx.provide(FEED, "self"));
            assertEquals(FAILED, result.status());
            assertTrue(result.failureReason().contains("循环服务依赖"));
            assertEquals(ACTIVE, app.mount("healthy", (ctx, config) -> {}).status());
        }
    }
}
