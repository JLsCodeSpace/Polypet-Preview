package cn.edu.buaa.soft.polypet.kernel.config;

import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 归档根目录中 plugin.json 的元数据。读取它即可知道包内的插件和服务依赖。
 *
 * <p>封装与组合：包持有插件描述，每一层在构造时验证自己的约束并复制集合。
 */
public record PluginManifest(int apiVersion, @JsonProperty("package") String packageId, String version,
                             Map<String, String> name, String category,
                             Map<String, String> description, List<PluginDefinition> plugins) {

    /** 当前支持的插件 API 版本。 */
    public static final int API_VERSION = 1;

    /** 校验包信息、API 版本和包内插件 ID 的唯一性。 */
    public PluginManifest {
        if (apiVersion != API_VERSION) {
            throw new IllegalArgumentException("不兼容的插件 API 版本：" + apiVersion + "，当前为 " + API_VERSION);
        }
        requireText(packageId, "package");
        requireText(version, "version");
        if (name == null || name.isEmpty() || name.values().stream().anyMatch(value -> value == null || value.isBlank())) {
            throw new IllegalArgumentException("插件包至少需要一个非空的显示名");
        }
        name = Map.copyOf(name);
        category = category == null ? "feature" : category;
        if (!category.equals("feature") && !category.equals("system")) {
            throw new IllegalArgumentException("category 只能是 feature 或 system：" + category);
        }
        description = description == null ? Map.of() : Map.copyOf(description);
        if (plugins == null || plugins.isEmpty()) {
            throw new IllegalArgumentException("插件包至少需要声明一个插件");
        }
        plugins = List.copyOf(plugins);
        Set<String> seenIds = new HashSet<>();
        for (PluginDefinition plugin : plugins) {
            if (!seenIds.add(plugin.id())) {
                throw new IllegalArgumentException("包内存在重复的插件 ID：" + plugin.id());
            }
        }
    }

    /** 包的归属：清单里写的是小写单词，对外换成 API 的枚举。 */
    public PackageCategory packageCategory() {
        return category.equals("system") ? PackageCategory.SYSTEM : PackageCategory.FEATURE;
    }

    /** 一份插件定义，供内核在创建插件实例之前检查其依赖。 */
    public record PluginDefinition(String id, String entry, List<String> inject, List<String> optional,
                                   List<String> provides, Map<String, String> description, boolean essential) {

        /** 补全可选字段并检查依赖声明。 */
        public PluginDefinition {
            requireText(id, "id");
            requireText(entry, "entry");
            inject = serviceNames(inject);
            optional = serviceNames(optional);
            provides = serviceNames(provides);
            description = description == null ? Map.of() : Map.copyOf(description);
            if (optional.stream().anyMatch(inject::contains)) {
                throw new IllegalArgumentException("同一个服务不能同时是必需和可选依赖：" + id);
            }
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("插件清单必须填写 " + field);
        }
    }

    private static List<String> serviceNames(List<String> names) {
        if (names == null) {
            return List.of();
        }
        List<String> copy = List.copyOf(names);
        // 通过公开 ServiceKey 工厂复用 API 的命名契约，内核无需维护另一套规则。
        copy.forEach(name -> ServiceKey.of(name, Object.class));
        if (new HashSet<>(copy).size() != copy.size()) {
            throw new IllegalArgumentException("重复声明的服务：" + copy);
        }
        return copy;
    }
}
