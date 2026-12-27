package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;

import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.ACTIVE;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.DISABLED;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.FAILED;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.PENDING;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.finish;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.plugin;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.provider;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 启用提供同一服务的另一个条目时，旧提供方自动让位。 */
class ProviderReplacementTest {
    private static final ServiceKey<String> FEED = ServiceKey.of("feed", String.class);
    @TempDir Path home;

    @Test
    void enablingAnotherProviderReplacesTheRunningOneInASinglePublish() {
        List<String> steps = new CopyOnWriteArrayList<>();
        List<EntryInfo> changes = new CopyOnWriteArrayList<>();
        try (var app = new KernelTestSupport(home, plugin("observer"), plugin("user", List.of("feed"), List.of()),
                provider("old", false, "feed"), provider("new", false, "feed"))) {
            app.mount("observer", (ctx, config) -> ctx.on(LoaderService.CHANGED, changes::add));
            app.mount("user", (ctx, config) -> {
                String source = ctx.get(FEED);
                steps.add("user+" + source);
                ctx.effect(() -> () -> steps.add("user-" + source));
            });
            app.mount("old", feed("old", steps));
            assertEquals(DISABLED, app.mount("new", false, feed("new", steps)).status());
            steps.clear();
            changes.clear();

            EntryInfo started = finish(app.kernel.setEnabled("new", true));

            assertEquals(ACTIVE, started.status());
            assertEquals(List.of("feed"), started.provides());
            assertEquals(DISABLED, app.entry("old").status());
            assertEquals(List.of("user-old", "old-", "new+", "user+new"), steps, "消费方先停，并且只重启一次");
            assertEquals(List.of(app.entry("old"), started), changes, "不发布两个都停用的中间状态");

            finish(app.kernel.setEnabled("old", true));
            assertEquals(ACTIVE, app.entry("old").status());
            assertEquals(DISABLED, app.entry("new").status());
            assertTrue(app.errors.isEmpty());
        }
    }

    @Test
    void repeatedOrFailedEntriesDoNotDisturbTheRunningProvider() {
        List<String> steps = new CopyOnWriteArrayList<>();
        try (var app = new KernelTestSupport(home, provider("old", false, "feed"), provider("new", false, "feed"))) {
            app.mount("old", feed("old", steps));
            EntryInfo conflict = app.mount("new", feed("new", steps));
            assertEquals(FAILED, conflict.status(), "配置里两个都启用时，启动仍只保留第一个");
            steps.clear();

            assertEquals(FAILED, finish(app.kernel.setEnabled("new", true)).status());
            assertEquals(ACTIVE, finish(app.kernel.setEnabled("old", true)).status());
            assertEquals(List.of(), steps);

            finish(app.kernel.setEnabled("new", false));
            assertEquals(ACTIVE, app.entry("old").status());
            assertEquals(ACTIVE, finish(app.kernel.setEnabled("new", true)).status());
            assertEquals(DISABLED, app.entry("old").status());
        }
    }

    @Test
    void anEssentialProviderIsNeverReplacedAndNothingElseStops() {
        List<String> steps = new CopyOnWriteArrayList<>();
        try (var app = new KernelTestSupport(home, provider("optional", false, "bridge"),
                provider("essential", true, "feed"), provider("greedy", false, "feed", "bridge"))) {
            app.mount("optional", (ctx, config) -> {});
            app.mount("essential", feed("essential", steps));
            app.mount("greedy", false, feed("greedy", steps));
            List<EntryInfo> before = app.kernel.entries();
            steps.clear();

            var refused = assertThrows(CompletionException.class, () -> finish(app.kernel.setEnabled("greedy", true)));

            assertInstanceOf(IllegalStateException.class, refused.getCause());
            assertTrue(refused.getCause().getMessage().contains("essential"));
            assertEquals(before, app.kernel.entries());
            assertEquals(List.of(), steps);
        }
    }

    @Test
    void disabledEntriesReportWhatTheyWouldWaitFor() {
        List<EntryInfo> changes = new CopyOnWriteArrayList<>();
        try (var app = new KernelTestSupport(home, plugin("observer"), plugin("user", List.of("feed"), List.of()),
                provider("source", false, "feed"))) {
            app.mount("observer", (ctx, config) -> ctx.on(LoaderService.CHANGED, changes::add));
            assertEquals(List.of("feed"), app.mount("user", false, (ctx, config) -> {}).missingServices());

            app.mount("source", feed("source", new CopyOnWriteArrayList<>()));
            assertEquals(DISABLED, app.entry("user").status());
            assertEquals(List.of(), app.entry("user").missingServices());
            assertTrue(changes.contains(app.entry("user")), "缺失的服务变化后要通知界面");

            finish(app.kernel.setEnabled("source", false));
            assertEquals(List.of("feed"), app.entry("user").missingServices());
            assertEquals(PENDING, finish(app.kernel.setEnabled("user", true)).status());
        }
    }

    private static Plugin<Void> feed(String name, List<String> steps) {
        return (ctx, config) -> {
            steps.add(name + "+");
            ctx.effect(() -> () -> steps.add(name + "-"));
            ctx.provide(FEED, name);
        };
    }
}
