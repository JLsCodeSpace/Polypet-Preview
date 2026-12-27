package cn.edu.buaa.soft.polypet.kernel.startup;

import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.kernel.config.ConfigStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KernelHostTest {

    @TempDir
    Path temporary;

    @Test
    void startsExternalPluginsWithTheirOwnConfigAndReleasesShadowAndLock() throws Exception {
        AppPaths paths = new AppPaths(temporary.resolve("home"));
        Files.createDirectories(paths.pluginsDir());
        Path abandoned = Files.createDirectories(paths.shadowDir().resolve("session-123"));
        Files.writeString(abandoned.resolve("sample-" + "a".repeat(64) + ".jar"), "旧副本");
        Files.writeString(abandoned.resolve("copy-123.tmp"), "旧临时文件");
        Path original = paths.pluginsDir().resolve("sample.jar");
        writeSampleJar(original);
        Files.writeString(paths.pluginsDir().resolve("damaged.jar"), "无效的 JAR");
        Files.writeString(paths.configFile(), """
                {"version":1,"entries":[
                  {"id":"consumer","plugin":"sample","config":{"title":"来自配置"}},
                  {"id":"broken","plugin":"fault"},
                  {"id":"bad-config","plugin":"sample","config":{"title":42}},
                  {"id":"off","plugin":"sample","disabled":true}
                ]}
                """);
        List<String> notifications = new ArrayList<>();
        CountDownLatch exited = new CountDownLatch(1);
        ConfigStore store = new ConfigStore(paths);
        KernelLog logs = new KernelLog(paths);
        KernelHost host = KernelHost.start(paths, store, logs, Runnable::run, notifications::add, reason -> exited.countDown())
                .orElseThrow();

        try {
            assertFalse(Files.exists(abandoned));
            assertEquals("来自配置", Files.readString(paths.dataDir().resolve("consumer/started.txt")));
            assertFalse(Files.exists(paths.dataDir().resolve("off")));
            assertFalse(Files.exists(paths.dataDir().resolve("bad-config")));
            String errors = Files.readString(paths.errorLog());
            assertTrue(errors.contains("damaged.jar"));
            assertTrue(errors.contains("条目 broken，版本 1.0.0"));
            assertTrue(errors.contains("测试插件主动失败"));
            assertTrue(errors.contains("条目 bad-config，版本 1.0.0"));
            assertTrue(errors.contains("插件配置无效：字段 title 应为字符串"));
            assertTrue(notifications.isEmpty());
            assertTrue(KernelHost.start(paths, store, logs, Runnable::run, notifications::add, reason -> {})
                    .isEmpty());

            // 实际加载过类后，Windows 仍允许替换原 JAR。
            Path replacement = Files.writeString(paths.pluginsDir().resolve("pending.tmp"), "替换内容");
            Files.move(replacement, original, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            assertEquals("替换内容", Files.readString(original));
            try (var shadows = Files.walk(paths.shadowDir())) {
                assertTrue(shadows.anyMatch(path -> path.getFileName().toString().matches("sample-[0-9a-f]{64}\\.jar")));
            }
        } finally {
            host.exit();
            host.exit();
            assertTrue(exited.await(10, TimeUnit.SECONDS), "应在正常退出时释放全部资源");
        }

        assertEquals("已撤销", Files.readString(paths.dataDir().resolve("consumer/stopped.txt")));
        try (var shadows = Files.list(paths.shadowDir());
             var reopened = SingleInstance.tryAcquire(paths).orElseThrow()) {
            assertEquals(0, shadows.count());
        }
    }

    @Test
    void preservesUnknownFilesAndSkipsReclamationWhileAnotherHostOwnsTheLock() throws Exception {
        AppPaths paths = new AppPaths(temporary);
        Path session = Files.createDirectories(paths.shadowDir().resolve("session-456"));
        Path copy = Files.writeString(session.resolve("copy-42.tmp"), "待清理");
        Path note = Files.writeString(session.resolve("notes.txt"), "保留");
        Path nested = Files.createDirectory(session.resolve("subdir"));
        Path unrelated = Files.createDirectories(paths.shadowDir().resolve("session-manual")).resolve("copy-7.tmp");
        Files.writeString(unrelated, "保留");
        KernelLog logs = new KernelLog(paths);
        try (var held = SingleInstance.tryAcquire(paths).orElseThrow()) {
            assertTrue(KernelHost.start(paths, new ConfigStore(paths), logs, Runnable::run, notice -> {}, reason -> {}).isEmpty());
            assertTrue(Files.exists(copy));
        }
        var exited = new CountDownLatch(1);
        KernelHost host = KernelHost.start(paths, new ConfigStore(paths), logs, Runnable::run,
                notice -> {}, reason -> exited.countDown()).orElseThrow();
        host.exit();
        assertTrue(exited.await(10, TimeUnit.SECONDS));
        assertFalse(Files.exists(copy));
        assertTrue(Files.exists(note));
        assertTrue(Files.isDirectory(nested));
        assertTrue(Files.exists(unrelated));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            [{"id":"fault-1","plugin":"fault"},{"id":"fault-2","plugin":"fault"}] | 测试插件主动失败
            [{"id":"off","plugin":"fault","disabled":true}] | 已停用
            [{"id":"waiting","plugin":"waiting"}] | 等待服务：dependency
            [{"id":"missing","plugin":"absent"}] | 找不到插件 absent
            [] | 配置未包含插件条目
            """)
    void reportsWhenNoEntryIsActiveAndReleasesTheLock(String entries, String expectedReason) throws Exception {
        AppPaths paths = new AppPaths(temporary.resolve("home"));
        Files.createDirectories(paths.pluginsDir());
        writeSampleJar(paths.pluginsDir().resolve("sample.jar"));
        Files.writeString(paths.configFile(), "{\"version\":1,\"entries\":" + entries + "}");
        List<String> notifications = new ArrayList<>();
        CountDownLatch exited = new CountDownLatch(1);
        ConfigStore store = new ConfigStore(paths);
        KernelLog logs = new KernelLog(paths);
        KernelHost host = KernelHost.start(paths, store, logs, Runnable::run, notifications::add, reason -> {
            reason.ifPresent(notifications::add);
            exited.countDown();
        })
                .orElseThrow();

        try {
            assertTrue(exited.await(5, TimeUnit.SECONDS), "没有运行条目时应自动退出");
            assertEquals(1, notifications.size());
            String message = notifications.getFirst();
            assertTrue(message.contains("Polypet 将退出"));
            assertTrue(message.contains(expectedReason));
            try (var reopened = SingleInstance.tryAcquire(paths).orElseThrow();
                 var shadows = Files.list(paths.shadowDir())) {
                assertEquals(0, shadows.count());
            }
        } finally {
            host.exit();
            assertTrue(exited.await(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void keepsMissingPluginsInOrderAndPublishesTheFailureAlongsideHealthyPlugins() throws Exception {
        AppPaths paths = new AppPaths(temporary.resolve("home"));
        Files.createDirectories(paths.pluginsDir());
        writeSampleJar(paths.pluginsDir().resolve("sample.jar"));
        Files.writeString(paths.configFile(), """
                {"version":1,"entries":[
                  {"id":"missing-first","plugin":"missing-alpha"},
                  {"id":"consumer","plugin":"sample","config":{"title":"可运行"}},
                  {"id":"missing-last","plugin":"missing-beta"}
                ]}
                """);
        List<String> notifications = new ArrayList<>();
        CountDownLatch exited = new CountDownLatch(1);
        KernelHost host = KernelHost.start(paths, new ConfigStore(paths), new KernelLog(paths), Runnable::run,
                notifications::add, reason -> exited.countDown()).orElseThrow();

        try {
            Path data = paths.dataDir().resolve("consumer");
            assertEquals("可运行", Files.readString(data.resolve("started.txt")));
            assertEquals("sample", Files.readString(data.resolve("packages.txt")));
            assertTrue(Files.readString(data.resolve("initial.txt")).contains("missing-first:FAILED:"));
            String snapshot = Files.readString(data.resolve("entries.txt"));
            List<String> entries = snapshot.lines().toList();
            assertEquals(3, entries.size());
            assertTrue(entries.get(0).startsWith("missing-first:FAILED:"));
            assertTrue(entries.get(0).contains("missing-alpha"));
            assertEquals("consumer:ACTIVE:", entries.get(1));
            assertTrue(entries.get(2).startsWith("missing-last:FAILED:"));
            assertTrue(entries.get(2).contains("missing-beta"));
            assertTrue(Files.readString(paths.errorLog()).contains("找不到插件 missing-beta"));
            assertTrue(notifications.isEmpty());
            assertEquals(1, exited.getCount());
        } finally {
            host.exit();
            assertTrue(exited.await(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void disabledMissingPluginSurvivesHostRestartUntilEnabledAgain() throws Exception {
        AppPaths paths = new AppPaths(temporary.resolve("home"));
        Files.createDirectories(paths.pluginsDir());
        writeSampleJar(paths.pluginsDir().resolve("sample.jar"));
        Files.writeString(paths.configFile(), """
                {"version":1,"entries":[
                  {"id":"missing","plugin":"absent"},
                  {"id":"consumer","plugin":"sample","config":{"title":"可运行","toggleEntry":"missing"}}
                ]}
                """);
        Path data = paths.dataDir().resolve("consumer");
        String failed = "missing:FAILED:找不到插件 absent";
        String disabled = "missing:DISABLED:";
        ConfigStore store = new ConfigStore(paths);

        runHostSession(paths);
        assertEquals(failed, Files.readString(data.resolve("initial.txt")));
        assertEquals(List.of(disabled, "consumer:ACTIVE:"), Files.readAllLines(data.resolve("entries.txt")));
        assertTrue(store.load().config().entries().getFirst().disabled());

        runHostSession(paths);
        assertEquals(disabled, Files.readString(data.resolve("initial.txt")));
        assertEquals(List.of(failed, "consumer:ACTIVE:"), Files.readAllLines(data.resolve("entries.txt")));
        assertFalse(store.load().config().entries().getFirst().disabled());
    }

    private void runHostSession(AppPaths paths) throws Exception {
        var exited = new CountDownLatch(1);
        var notifications = new ArrayList<String>();
        KernelHost host = KernelHost.start(paths, new ConfigStore(paths), new KernelLog(paths), Runnable::run,
                notifications::add, reason -> exited.countDown()).orElseThrow();
        host.exit();
        assertTrue(exited.await(10, TimeUnit.SECONDS), "退出前须完成已排队的启停和配置保存");
        assertTrue(notifications.isEmpty());
    }

    private void writeSampleJar(Path jar) throws IOException, URISyntaxException {
        Path classes = Files.createDirectory(temporary.resolve("classes"));
        Path source = Files.writeString(temporary.resolve("Sample.java"), """
                package fixture;

                import cn.edu.buaa.soft.polypet.api.Context;
                import cn.edu.buaa.soft.polypet.api.Plugin;
                import cn.edu.buaa.soft.polypet.api.service.app.AppService;
                import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
                import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
                import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
                import java.io.UncheckedIOException;
                import java.nio.file.Files;

                public final class Sample implements Plugin<Sample.Settings> {
                    public record Settings(String title, String toggleEntry) {}

                    public void apply(Context ctx, Settings config) throws Exception {
                        ctx.get(AppService.KEY);
                        LoaderService loader = ctx.get(LoaderService.KEY);
                        var dir = ctx.dataDir();
                        Files.writeString(dir.resolve("started.txt"), config.title());
                        Files.writeString(dir.resolve("packages.txt"), loader.packages().getFirst().id());
                        Files.writeString(dir.resolve("initial.txt"), entryList(loader));
                        ctx.on(LoaderService.CHANGED, entry -> {
                            try {
                                Files.writeString(dir.resolve("entries.txt"), entryList(loader));
                            } catch (java.io.IOException exception) {
                                throw new UncheckedIOException(exception);
                            }
                        });
                        if (config.toggleEntry() != null) {
                            EntryInfo target = loader.entries().stream()
                                    .filter(entry -> entry.id().equals(config.toggleEntry())).findFirst().orElseThrow();
                            loader.setEnabled(target.id(), target.status() == EntryStatus.DISABLED);
                        }
                        ctx.effect(() -> () -> {
                            try {
                                Files.writeString(dir.resolve("stopped.txt"), "已撤销");
                            } catch (java.io.IOException exception) {
                                throw new UncheckedIOException(exception);
                            }
                        });
                    }

                    private static String entryList(LoaderService loader) {
                        return String.join("\\n", loader.entries().stream().map(Sample::describe).toList());
                    }

                    private static String describe(EntryInfo entry) {
                        return entry.id() + ":" + entry.status() + ":" + entry.failureReason();
                    }

                    public static final class Fault implements Plugin<Void> {
                        public void apply(Context ctx, Void config) {
                            throw new IllegalStateException("测试插件主动失败");
                        }
                    }
                }
                """);
        Path apiClasses = Path.of(Plugin.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-encoding", "UTF-8", "-classpath", apiClasses.toString(), "-d", classes.toString(), source.toString()));
        try (var output = new JarOutputStream(Files.newOutputStream(jar));
             var files = Files.walk(classes)) {
            output.putNextEntry(new JarEntry("plugin.json"));
            output.write("""
                    {"apiVersion":1,"package":"sample","version":"1.0.0","name":{"zh-CN":"测试包"},"plugins":[
                      {"id":"sample","entry":"fixture.Sample","inject":["app","loader"]},
                      {"id":"fault","entry":"fixture.Sample$Fault"},
                      {"id":"waiting","entry":"fixture.Sample$Fault","inject":["dependency"]}
                    ]}
                    """.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            for (Path compiled : files.filter(Files::isRegularFile).toList()) {
                output.putNextEntry(new JarEntry(classes.relativize(compiled).toString().replace('\\', '/')));
                Files.copy(compiled, output);
                output.closeEntry();
            }
        }
    }
}
