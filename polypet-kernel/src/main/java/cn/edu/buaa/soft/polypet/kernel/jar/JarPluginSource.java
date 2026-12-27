package cn.edu.buaa.soft.polypet.kernel.jar;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;
import cn.edu.buaa.soft.polypet.kernel.PluginSource;
import cn.edu.buaa.soft.polypet.kernel.config.ManifestReader;
import cn.edu.buaa.soft.polypet.kernel.config.PluginConfigReader;
import cn.edu.buaa.soft.polypet.kernel.config.PluginManifest;
import cn.edu.buaa.soft.polypet.kernel.startup.AppPaths;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 以外部 JAR 为插件来源。扫描只读清单，实例化由内核在依赖就绪时触发。
 *
 * <p>策略模式：内核通过 PluginSource 使用类路径或 JAR，生命周期流程共用。
 * 组合与封装：来源管理每个包的类加载器和影子文件。
 */
public final class JarPluginSource implements PluginSource, AutoCloseable {

    private static final Pattern SESSION_NAME = Pattern.compile("session-[0-9]+");
    private static final Pattern SHADOW_FILE = Pattern.compile("(?s).*-[0-9a-f]{64}\\.jar|copy-[0-9]+\\.tmp");
    private final Logger logger;
    private final Path shadowSession;
    private final List<Archive> archives = new ArrayList<>();
    private final Map<String, EntryPoint> plugins = new HashMap<>();
    private boolean closed;

    /** 由持有数据目录单实例锁的宿主在创建新会话之前调用，回收上次中断留下的内核文件。 */
    public static void cleanPreviousSessions(AppPaths paths, Logger log) {
        Path root = paths.shadowDir();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (var sessions = Files.newDirectoryStream(root, "session-*")) {
            Path expectedRoot = paths.homeDir().toRealPath().resolve(root.getFileName());
            if (!root.toRealPath().equals(expectedRoot)) {
                return;
            }
            for (Path session : sessions) {
                if (!SESSION_NAME.matcher(session.getFileName().toString()).matches()
                        || !Files.isDirectory(session, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                try {
                    if (session.toRealPath().equals(expectedRoot.resolve(session.getFileName()))) {
                        cleanSession(session);
                    }
                } catch (IOException | DirectoryIteratorException failure) {
                    log.warn("清理上次插件会话失败：" + session.getFileName(), failure);
                }
            }
        } catch (IOException | DirectoryIteratorException failure) {
            log.warn("读取旧插件会话失败", failure);
        }
    }

    private static void cleanSession(Path session) throws IOException {
        boolean empty = true;
        try (var files = Files.newDirectoryStream(session)) {
            for (Path file : files) {
                if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                        && SHADOW_FILE.matcher(file.getFileName().toString()).matches()) {
                    Files.deleteIfExists(file);
                } else {
                    empty = false;
                }
            }
        }
        if (empty) {
            Files.deleteIfExists(session);
        }
    }

    /** 扫描数据目录中的 JAR。单个坏包记入日志，其余包继续加载。 */
    public JarPluginSource(AppPaths paths, Logger logger) throws IOException {
        this.logger = logger;
        Files.createDirectories(paths.pluginsDir());
        Files.createDirectories(paths.shadowDir());
        try (Stream<Path> candidates = Files.list(paths.pluginsDir())) {
            List<Path> jars = candidates.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .sorted().toList();
            shadowSession = Files.createTempDirectory(paths.shadowDir(), "session-");
            Set<String> packageIds = new HashSet<>();
            for (Path jar : jars) {
                register(jar, packageIds);
            }
        }
    }

    /** 按包 ID 顺序返回清单快照，供插件中心显示。 */
    public List<PackageInfo> packages() {
        return archives.stream().map(Archive::info).sorted(Comparator.comparing(PackageInfo::id)).toList();
    }

    /** 查询插件的运行时清单，未知 ID 会报告错误。 */
    @Override
    public Definition describe(String pluginId) {
        return entryPoint(pluginId).definition();
    }

    /** 反射工厂：通过清单和所属包的加载器创建每个运行条目的独立实例。 */
    @Override
    public Plugin<?> instantiate(String pluginId) throws Exception {
        EntryPoint entryPoint = entryPoint(pluginId);
        Class<?> type = Class.forName(entryPoint.className(), false, entryPoint.loader());
        if (type.getClassLoader() != entryPoint.loader()) {
            throw new IllegalArgumentException("插件入口应位于自己的 JAR：" + entryPoint.className());
        }
        try {
            return type.asSubclass(Plugin.class).getConstructor().newInstance();
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Exception cause) {
                throw cause;
            }
            if (failure.getCause() instanceof Error cause) {
                throw cause;
            }
            throw failure;
        }
    }

    /** 委托 JSON 转换器创建插件自己的配置对象。 */
    @Override
    public Object resolveConfig(Plugin<?> plugin, Object config) {
        return PluginConfigReader.resolve(plugin, config);
    }

    private void register(Path jar, Set<String> packageIds) {
        Path shadow = null;
        PluginClassLoader loader = null;
        try {
            shadow = shadowCopy(jar);
            PluginManifest manifest = readManifest(shadow);
            if (packageIds.contains(manifest.packageId())) {
                throw new IOException("重复的插件包 ID：" + manifest.packageId());
            }
            for (var plugin : manifest.plugins()) {
                if (plugins.containsKey(plugin.id())) {
                    throw new IOException("重复的插件 ID：" + plugin.id());
                }
            }
            var info = new PackageInfo(manifest.packageId(), localized(manifest.name(), manifest.packageId()),
                    manifest.version(), manifest.packageCategory(), localized(manifest.description(), ""));
            loader = new PluginClassLoader(shadow.toUri().toURL(), Plugin.class.getClassLoader());
            Map<String, EntryPoint> entries = new HashMap<>();
            for (var plugin : manifest.plugins()) {
                var definition = new Definition(plugin.id(), info, localized(plugin.description(), ""),
                        plugin.essential(), plugin.inject(), plugin.optional(), plugin.provides());
                entries.put(plugin.id(), new EntryPoint(definition, plugin.entry(), loader));
            }
            archives.add(new Archive(info, shadow, loader));
            plugins.putAll(entries);
            packageIds.add(manifest.packageId());
        } catch (IOException | RuntimeException error) {
            release(loader, shadow);
            logger.error("无法加载插件包 " + jar.getFileName(), error);
        }
    }

    private Path shadowCopy(Path original) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("运行环境缺少 SHA-256", impossible);
        }
        Path staging = Files.createTempFile(shadowSession, "copy-", ".tmp");
        try {
            try (InputStream input = new DigestInputStream(Files.newInputStream(original), digest)) {
                Files.copy(input, staging, StandardCopyOption.REPLACE_EXISTING);
            }
            String fileName = original.getFileName().toString();
            Path shadow = shadowSession.resolve(fileName.substring(0, fileName.length() - 4)
                    + "-" + HexFormat.of().formatHex(digest.digest()) + ".jar");
            return Files.move(staging, shadow);
        } catch (IOException | RuntimeException error) {
            try {
                Files.deleteIfExists(staging);
            } catch (IOException cleanup) {
                error.addSuppressed(cleanup);
            }
            throw error;
        }
    }

    private static PluginManifest readManifest(Path shadow) throws IOException {
        try (JarFile jar = new JarFile(shadow.toFile())) {
            var archiveManifest = jar.getManifest();
            if (archiveManifest != null && archiveManifest.getMainAttributes().containsKey(Attributes.Name.CLASS_PATH)) {
                throw new IOException("插件 JAR 不能通过 Class-Path 引入其他 JAR");
            }
            var manifest = jar.getJarEntry("plugin.json");
            try (InputStream input = manifest == null ? null : jar.getInputStream(manifest)) {
                return ManifestReader.read(input);
            }
        }
    }

    private static String localized(Map<String, String> texts, String fallback) {
        String language = Locale.getDefault().toLanguageTag();
        return texts.getOrDefault(language, texts.getOrDefault("zh-CN",
                texts.entrySet().stream().min(Map.Entry.comparingByKey()).map(Map.Entry::getValue).orElse(fallback)));
    }

    private EntryPoint entryPoint(String id) {
        if (closed) {
            throw new IllegalStateException("JAR 插件来源已关闭");
        }
        EntryPoint entry = plugins.get(id);
        if (entry == null) {
            throw new IllegalArgumentException("找不到插件：" + id);
        }
        return entry;
    }

    /** 内核停止后释放全部类加载器，并清理这次启动的影子副本。 */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        plugins.clear();
        for (Archive archive : archives.reversed()) {
            release(archive.loader(), archive.shadow());
        }
        archives.clear();
        release(null, shadowSession);
    }

    private void release(PluginClassLoader loader, Path path) {
        if (loader != null) {
            try {
                loader.close();
            } catch (IOException failure) {
                logger.error("关闭插件类加载器失败", failure);
            }
        }
        if (path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException failure) {
                logger.error("清理插件影子副本失败：" + path.getFileName(), failure);
            }
        }
    }

    private record Archive(PackageInfo info, Path shadow, PluginClassLoader loader) {
    }

    private record EntryPoint(Definition definition, String className, PluginClassLoader loader) {
    }
}
