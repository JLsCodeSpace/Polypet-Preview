package cn.edu.buaa.soft.polypet.kernel.startup;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;
import cn.edu.buaa.soft.polypet.kernel.ClasspathPluginSource;
import cn.edu.buaa.soft.polypet.kernel.Kernel;
import cn.edu.buaa.soft.polypet.kernel.KernelEntry;
import cn.edu.buaa.soft.polypet.kernel.PluginSource;
import cn.edu.buaa.soft.polypet.kernel.config.AppConfig;
import cn.edu.buaa.soft.polypet.kernel.config.ConfigStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostLoaderServiceTest {

    @TempDir
    Path directory;

    @Test
    void persistsRapidChangesInOrderAndChecksInvalidRequestsImmediately() throws IOException {
        AppPaths paths = new AppPaths(directory);
        ConfigStore store = new ConfigStore(paths);
        AppConfig config = new AppConfig(1, List.of(
                new AppConfig.Entry("essential", "essential", false, null),
                new AppConfig.Entry("option", "option", false, null)));
        store.save(config);
        PackageInfo info = new PackageInfo("sample", "测试包", "1.0.0", PackageCategory.FEATURE);
        var source = new ClasspathPluginSource(getClass().getClassLoader(), List.of(
                entryPoint("essential", info, true), entryPoint("option", info, false)));
        try (var kernel = new Kernel(source, directory)) {
            mount(kernel);
            try (var loader = new HostLoaderService(kernel, store, config, List.of(info), new KernelLog(paths).forKernel())) {
                assertEquals(List.of(info), loader.packages());
                assertEquals(List.of("essential", "option"), loader.entries().stream().map(entry -> entry.id()).toList());
                assertThrows(IllegalStateException.class, () -> loader.setEnabled("essential", false));
                assertThrows(IllegalArgumentException.class, () -> loader.setEnabled("unknown", false));
                loader.setEnabled("option", false);
                loader.setEnabled("option", true);
                loader.setEnabled("option", false);
                loader.setEnabled("option", false);
            }
            assertEquals(EntryStatus.DISABLED, kernel.entries().getLast().status());
            assertTrue(store.load().config().entries().getLast().disabled());
        }
    }

    @Test
    void reportsSaveFailureAndRetriesTheSameRequest() throws IOException {
        AppPaths paths = new AppPaths(directory);
        ConfigStore store = new ConfigStore(paths);
        AppConfig config = new AppConfig(1, List.of(new AppConfig.Entry("option", "option", false, null)));
        Files.createDirectory(paths.configFile());
        PackageInfo info = new PackageInfo("sample", "测试包", "1.0.0", PackageCategory.FEATURE);
        var source = new ClasspathPluginSource(getClass().getClassLoader(), List.of(entryPoint("option", info, false)));
        try (var kernel = new Kernel(source, directory)) {
            kernel.mount(new KernelEntry("option", "option", null, true)).join();
            try (var loader = new HostLoaderService(kernel, store, config, List.of(info), new KernelLog(paths).forKernel())) {
                var failed = loader.setEnabledAsync("option", false).toCompletableFuture().join();
                assertFalse(failed.saved());
                assertEquals(EntryStatus.DISABLED, failed.entry().status());
                Files.delete(paths.configFile());
                var retried = loader.setEnabledAsync("option", false).toCompletableFuture().join();
                assertTrue(retried.saved());
                assertEquals(failed.entry(), retried.entry());
            }
            assertEquals(EntryStatus.DISABLED, kernel.entries().getFirst().status());
            assertTrue(Files.readString(paths.errorLog()).contains("保存插件条目失败：option"));
            assertTrue(store.load().config().entries().getFirst().disabled());
        }
    }

    @Test
    void savesTheReplacedProviderAsDisabledTogetherWithTheNewOne() throws IOException {
        AppPaths paths = new AppPaths(directory);
        ConfigStore store = new ConfigStore(paths);
        AppConfig config = new AppConfig(1, List.of(
                new AppConfig.Entry("first", "first", false, null),
                new AppConfig.Entry("second", "second", true, null)));
        Files.createDirectory(paths.configFile());
        PackageInfo info = new PackageInfo("sample", "测试包", "1.0.0", PackageCategory.FEATURE);
        var source = new ClasspathPluginSource(getClass().getClassLoader(), List.of(
                provider("first", info), provider("second", info)));
        try (var kernel = new Kernel(source, directory)) {
            kernel.mount(new KernelEntry("first", "first", null, true)).join();
            kernel.mount(new KernelEntry("second", "second", null, false)).join();
            try (var loader = new HostLoaderService(kernel, store, config, List.of(info), new KernelLog(paths).forKernel())) {
                var unsaved = loader.setEnabledAsync("second", true).toCompletableFuture().join();
                assertFalse(unsaved.saved());
                assertEquals(List.of(EntryStatus.DISABLED, EntryStatus.ACTIVE),
                        loader.entries().stream().map(entry -> entry.status()).toList());
                Files.delete(paths.configFile());
                assertTrue(loader.setEnabledAsync("second", true).toCompletableFuture().join().saved());
                assertEquals(List.of(true, false),
                        store.load().config().entries().stream().map(AppConfig.Entry::disabled).toList());
            }
        }
    }

    private static void mount(Kernel kernel) {
        kernel.mount(new KernelEntry("essential", "essential", null, true)).join();
        kernel.mount(new KernelEntry("option", "option", null, true)).join();
    }

    private static ClasspathPluginSource.EntryPoint entryPoint(String id, PackageInfo info, boolean essential) {
        var definition = new PluginSource.Definition(id, info, "", essential, List.of(), List.of());
        return new ClasspathPluginSource.EntryPoint(definition, StubPlugin.class.getName());
    }

    private static ClasspathPluginSource.EntryPoint provider(String id, PackageInfo info) {
        var definition = new PluginSource.Definition(id, info, "", false, List.of(), List.of(), List.of("feed"));
        return new ClasspathPluginSource.EntryPoint(definition, StubPlugin.class.getName());
    }

    public static final class StubPlugin implements Plugin<Void> {

        @Override
        public void apply(Context ctx, Void config) {
        }
    }
}
