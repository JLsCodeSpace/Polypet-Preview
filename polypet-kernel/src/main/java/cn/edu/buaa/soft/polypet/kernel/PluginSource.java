package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;

import java.util.List;
import java.util.Objects;

/** 按插件 id 提供清单和新实例，供类路径模式和 jar 加载共用。仅由内核与加载器使用。 */
public interface PluginSource {
    /**
     * 读取插件清单的运行时信息，无需实例化插件。
     *
     * @throws IllegalArgumentException 插件 id 不存在
     */
    Definition describe(String pluginId);

    /** 为本次启动构造一个新实例。构造失败会使该条目进入故障状态。 */
    Plugin<?> instantiate(String pluginId) throws Exception;

    /**
     * 在内核线程上把条目的配置转换成插件需要的类型。类路径模式直接使用调用方传入的配置对象。
     * jar 来源可覆盖此方法进行反序列化，失败会使该条目进入故障状态。
     */
    default Object resolveConfig(Plugin<?> plugin, Object config) throws Exception {
        return config;
    }

    /**
     * 插件清单中生命周期所需的字段。依赖列表保持清单顺序，供等待状态显示。
     * provides 是清单声明的服务，内核据此判断哪些条目不能同时启用，真正提供仍以插件代码为准。
     */
    record Definition(String id, PackageInfo packageInfo, String description, boolean essential,
                      List<String> inject, List<String> optional, List<String> provides) {
        /** 校验清单字段，复制服务名列表。 */
        public Definition {
            if (Objects.requireNonNull(id, "插件 id").isBlank()) {
                throw new IllegalArgumentException("插件 id 不能为空");
            }
            Objects.requireNonNull(packageInfo, "插件包信息");
            Objects.requireNonNull(description, "插件说明");
            inject = validateNames(inject);
            optional = validateNames(optional);
            provides = validateNames(provides);
            if (optional.stream().anyMatch(inject::contains)) {
                throw new IllegalArgumentException("同一服务不能同时声明为必需和可选：" + id);
            }
        }

        /** 没有声明提供服务的插件。 */
        public Definition(String id, PackageInfo packageInfo, String description, boolean essential,
                          List<String> inject, List<String> optional) {
            this(id, packageInfo, description, essential, inject, optional, List.of());
        }

        private static List<String> validateNames(List<String> names) {
            List<String> unique = List.copyOf(names).stream().distinct().toList();
            unique.forEach(name -> ServiceKey.of(name, Object.class));
            return unique;
        }
    }
}
