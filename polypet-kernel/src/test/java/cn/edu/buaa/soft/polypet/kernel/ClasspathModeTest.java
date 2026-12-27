package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.ACTIVE;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.DISABLED;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.FAILED;
import static cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus.PENDING;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.finish;
import static cn.edu.buaa.soft.polypet.kernel.KernelTestSupport.plugin;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClasspathModeTest {
    private static final ServiceKey<Runnable> HELLO = ServiceKey.of("hello", Runnable.class);
    @TempDir Path home;

    @Test
    void helloUserWaitsStartsStopsAndResumes() {
        List<String> calls = new CopyOnWriteArrayList<>();
        var source = new ClasspathPluginSource(getClass().getClassLoader(), List.of(
                new ClasspathPluginSource.EntryPoint(plugin("hello"), Hello.class.getName()),
                new ClasspathPluginSource.EntryPoint(plugin("hello-user", List.of("hello"), List.of()),
                        HelloUser.class.getName())));

        try (var app = new Kernel(source, home)) {
            EntryInfo waiting = finish(app.mount(new KernelEntry("hello-user", "hello-user", new Trace(calls), true)));
            assertEquals(PENDING, waiting.status());
            assertEquals(List.of("hello"), waiting.missingServices());
            System.out.println("hello-user 等待 hello");

            assertEquals(ACTIVE, finish(app.mount(new KernelEntry("hello", "hello", new Trace(calls), true))).status());
            assertEquals(ACTIVE, app.entries().getFirst().status());
            assertEquals(List.of("调用 hello"), calls);
            System.out.println("hello 启动，hello-user 自动运行");

            assertEquals(DISABLED, finish(app.setEnabled("hello", false)).status());
            assertEquals(PENDING, app.entries().getFirst().status());
            assertEquals(List.of("调用 hello", "撤销 hello-user", "撤销 hello"), calls);
            System.out.println("hello 停用，hello-user 自动撤销并等待");

            assertEquals(ACTIVE, finish(app.setEnabled("hello", true)).status());
            assertEquals(ACTIVE, app.entries().getFirst().status());
            assertEquals(List.of("调用 hello", "撤销 hello-user", "撤销 hello", "调用 hello"), calls);
            System.out.println("hello 重新启用，hello-user 恢复运行");
        }
        assertEquals(List.of("调用 hello", "撤销 hello-user", "撤销 hello", "调用 hello", "撤销 hello-user", "撤销 hello"), calls);
    }

    @Test
    void invalidEntryClassesAndConfigFailIndividually() {
        var source = new ClasspathPluginSource(getClass().getClassLoader(), List.of(
                new ClasspathPluginSource.EntryPoint(plugin("missing"), "polypet.test.MissingPlugin"),
                new ClasspathPluginSource.EntryPoint(plugin("wrong-type"), String.class.getName()),
                new ClasspathPluginSource.EntryPoint(plugin("constructor"), BrokenConstructor.class.getName()),
                new ClasspathPluginSource.EntryPoint(plugin("hello"), Hello.class.getName())));

        try (var app = new KernelTestSupport(home, source)) {
            for (String id : List.of("missing", "wrong-type", "constructor")) {
                assertEquals(FAILED, finish(app.kernel.mount(new KernelEntry(id, id, null, true))).status());
            }
            assertEquals(FAILED, finish(app.kernel.mount(new KernelEntry("wrong-config", "hello", "字符串", true))).status());
            var trace = new Trace(new CopyOnWriteArrayList<>());
            assertEquals(ACTIVE, finish(app.kernel.mount(new KernelEntry("hello", "hello", trace, true))).status());
            assertEquals(4, app.errors.size());
            assertTrue(app.entry("constructor").failureReason().contains("测试构造失败"));
        }
    }

    @Test
    void loaderCanConvertConfigurationInsideTheStartupFailureBoundary() {
        var trace = new Trace(new CopyOnWriteArrayList<>());
        var invalid = new IOException("无法解析插件配置");
        var definition = plugin("hello");
        var classpath = new ClasspathPluginSource(getClass().getClassLoader(), List.of(
                new ClasspathPluginSource.EntryPoint(definition, Hello.class.getName())));
        var source = new PluginSource() {
            @Override
            public Definition describe(String pluginId) {
                return classpath.describe(pluginId);
            }

            @Override
            public Plugin<?> instantiate(String pluginId) throws Exception {
                return classpath.instantiate(pluginId);
            }

            @Override
            public Object resolveConfig(Plugin<?> instance, Object config) throws IOException {
                if (!"有效配置".equals(config)) {
                    throw invalid;
                }
                return trace;
            }
        };

        try (var app = new KernelTestSupport(home, source)) {
            var broken = new KernelEntry("broken", "hello", "无效配置", true);
            assertEquals(FAILED, finish(app.kernel.mount(broken)).status());
            assertSame(invalid, app.errors.getFirst().cause());
            var healthy = new KernelEntry("healthy", "hello", "有效配置", true);
            assertEquals(ACTIVE, finish(app.kernel.mount(healthy)).status());
        }
        assertEquals(List.of("撤销 hello"), trace.calls());
    }

    record Trace(List<String> calls) {}

    public static final class Hello implements Plugin<Trace> {
        private boolean started;

        @Override
        public void apply(Context ctx, Trace config) {
            if (started) {
                throw new IllegalStateException("同一实例被重复启动");
            }
            started = true;
            ctx.effect(() -> () -> config.calls().add("撤销 hello"));
            ctx.provide(HELLO, () -> config.calls().add("调用 hello"));
        }
    }

    public static final class HelloUser implements Plugin<Trace> {
        @Override
        public void apply(Context ctx, Trace config) {
            ctx.get(HELLO).run();
            ctx.effect(() -> () -> config.calls().add("撤销 hello-user"));
        }
    }

    public static final class BrokenConstructor implements Plugin<Void> {
        public BrokenConstructor() {
            throw new IllegalStateException("测试构造失败");
        }

        @Override
        public void apply(Context ctx, Void config) {}
    }
}
