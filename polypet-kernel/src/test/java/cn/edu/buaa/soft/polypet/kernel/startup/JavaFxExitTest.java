package cn.edu.buaa.soft.polypet.kernel.startup;

import cn.edu.buaa.soft.polypet.demo.DemoWindow;
import cn.edu.buaa.soft.polypet.kernel.config.ConfigStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class JavaFxExitTest {
    @TempDir Path temporary;

    @Test
    void closesTheRequestedInstanceAndExitsEvenWhenAnotherWindowFailsToClose() throws Exception {
        AppPaths paths = new AppPaths(temporary);
        Files.createDirectories(paths.pluginsDir());
        writePluginJar(paths.pluginsDir().resolve("windows.jar"));
        Files.writeString(paths.configFile(), """
                {"version":1,"entries":[
                  {"id":"demo-window","plugin":"window","config":{"title":"first"}},
                  {"id":"second-window","plugin":"window","config":{"title":"second"}},
                  {"id":"probe","plugin":"probe"}
                ]}
                """);

        // 子进程只从外部 JAR 加载测试插件，JavaFX 使用内置的无界面平台。
        Path tests = Path.of(getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
        String classpath = Arrays.stream(System.getProperty("surefire.test.class.path",
                        System.getProperty("java.class.path")).split(Pattern.quote(File.pathSeparator)))
                .filter(item -> !Path.of(item).toAbsolutePath().normalize().equals(tests))
                .collect(Collectors.joining(File.pathSeparator));
        Path output = temporary.resolve("process.log");
        Process process = new ProcessBuilder(ProcessHandle.current().info().command().orElseThrow(),
                "-Dglass.platform=Headless", "-Dprism.order=sw", "--enable-native-access=ALL-UNNAMED",
                "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                "-Djavafx.cachedir=" + temporary.resolve("fx"), "-Djava.io.tmpdir=" + temporary,
                "-Dpolypet.home=" + temporary, "-cp", classpath, PolypetMain.class.getName())
                .redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS), "窗口清理失败后应用仍在运行");
            assertEquals(0, process.exitValue(), new String(Files.readAllBytes(output), StandardCharsets.UTF_8));
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            }
        }

        var entries = new ConfigStore(paths).load().config().entries();
        assertFalse(entries.get(0).disabled());
        assertTrue(entries.get(1).disabled(), "第二个窗口的关闭按钮应停用自己的条目");
        assertTrue(Files.readString(paths.errorLog()).contains("close-probe-failed"));
        try (var lock = SingleInstance.tryAcquire(paths).orElseThrow(); var shadows = Files.list(paths.shadowDir())) {
            assertEquals(0, shadows.count());
        }
    }

    private static void writePluginJar(Path file) throws IOException {
        try (var jar = new JarOutputStream(Files.newOutputStream(file))) {
            jar.putNextEntry(new JarEntry("plugin.json"));
            String manifest = """
                    {"apiVersion":1,"package":"windows","version":"1","name":{"en":"Windows"},"plugins":[
                      {"id":"window","entry":"%s","inject":["loader"]},
                      {"id":"probe","entry":"%s","inject":["app"]}
                    ]}
                    """.formatted(DemoWindow.class.getName(), CloseProbePlugin.class.getName());
            jar.write(manifest.getBytes(StandardCharsets.UTF_8));
            jar.closeEntry();
            for (Class<?> type : List.of(DemoWindow.class, DemoWindow.Config.class, CloseProbePlugin.class)) {
                String name = type.getName().replace('.', '/') + ".class";
                jar.putNextEntry(new JarEntry(name));
                try (var bytes = type.getResourceAsStream("/" + name)) {
                    java.util.Objects.requireNonNull(bytes, name).transferTo(jar);
                }
                jar.closeEntry();
            }
        }
    }
}
