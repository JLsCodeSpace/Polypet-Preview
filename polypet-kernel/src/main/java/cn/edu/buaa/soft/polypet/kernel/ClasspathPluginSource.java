package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Plugin;

import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 使用调用方的类加载器按全限定类名创建插件，供编译期和联调使用。 */
public final class ClasspathPluginSource implements PluginSource {
    private final ClassLoader loader;
    private final Map<String, EntryPoint> plugins;

    /** 创建类路径来源。每个插件 id 只能配置一个入口类。 */
    public ClasspathPluginSource(ClassLoader loader, List<EntryPoint> entries) {
        this.loader = Objects.requireNonNull(loader, "插件类加载器");
        Map<String, EntryPoint> byId = new HashMap<>();
        for (EntryPoint entry : entries) {
            String id = entry.definition().id();
            if (byId.putIfAbsent(id, entry) != null) {
                throw new IllegalArgumentException("重复的插件 id：" + id);
            }
        }
        this.plugins = Map.copyOf(byId);
    }

    @Override
    public Definition describe(String pluginId) {
        return entryPoint(pluginId).definition();
    }

    @Override
    public Plugin<?> instantiate(String pluginId) throws Exception {
        String className = entryPoint(pluginId).className();
        Class<?> type = Class.forName(className, false, loader);
        try {
            return type.asSubclass(Plugin.class).getConstructor().newInstance();
        } catch (InvocationTargetException error) {
            if (error.getCause() instanceof Exception cause) {
                throw cause;
            }
            if (error.getCause() instanceof Error cause) {
                throw cause;
            }
            throw error;
        }
    }

    private EntryPoint entryPoint(String pluginId) {
        EntryPoint entry = plugins.get(Objects.requireNonNull(pluginId, "插件 id"));
        if (entry == null) {
            throw new IllegalArgumentException("没有这个插件：" + pluginId);
        }
        return entry;
    }

    /** 一个插件的运行时清单与入口类名。入口类需要 public 无参构造器。 */
    public record EntryPoint(Definition definition, String className) {
        /** 校验入口信息。类的加载和构造延迟到条目真正启动时。 */
        public EntryPoint {
            Objects.requireNonNull(definition, "插件清单");
            if (Objects.requireNonNull(className, "插件入口类名").isBlank()) {
                throw new IllegalArgumentException("插件入口类名不能为空");
            }
        }
    }
}
