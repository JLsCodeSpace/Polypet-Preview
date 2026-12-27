package cn.edu.buaa.soft.polypet.kernel;

import java.nio.file.Path;
import java.util.Objects;

/** 一条待挂载的应用条目。配置值由插件来源转换，类路径模式直接传入插件所需的对象。 */
public record KernelEntry(String id, String pluginId, Object config, boolean enabled) {
    /** 校验条目 id 可用作数据目录的单级名称。无配置的插件可以传入 null。 */
    public KernelEntry {
        Objects.requireNonNull(id, "条目 id");
        Path name = Path.of(id);
        if (id.isBlank() || id.endsWith(".") || id.endsWith(" ") || id.contains(":")
                || id.contains("/") || id.contains("\\") || name.getRoot() != null || name.getNameCount() != 1) {
            throw new IllegalArgumentException("条目 id 必须是单级目录名：" + id);
        }
        if (Objects.requireNonNull(pluginId, "插件 id").isBlank()) {
            throw new IllegalArgumentException("插件 id 不能为空");
        }
    }
}
