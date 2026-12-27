package cn.edu.buaa.soft.polypet.api.service.loader;

import java.util.Objects;

/**
 * 一个插件包（一个 jar）的只读信息，来自其 {@code plugin.json}。
 *
 * @param id       包 id（{@code plugin.json} 中的 {@code package}），如 {@code window-notes}
 * @param name     显示名（已按界面语言选好），如"敲击计数"
 * @param version  版本号，如 {@code 0.1.0}
 * @param category 归属，决定显示在控制中心的「插件」页还是「设置」页
 * @param description 整个包的一句话说明（已按界面语言选好），没有时为空串
 */
public record PackageInfo(String id, String name, String version, PackageCategory category, String description) {

    /**
     * 校验参数。
     *
     * @throws NullPointerException 任一参数为 {@code null}
     */
    public PackageInfo {
        Objects.requireNonNull(id, "包 id 不能为 null");
        Objects.requireNonNull(name, "包名不能为 null");
        Objects.requireNonNull(version, "版本号不能为 null");
        Objects.requireNonNull(category, "归属不能为 null");
        Objects.requireNonNull(description, "包说明不能为 null，没有时用空串");
    }

    /** 没有整包说明的插件包。 */
    public PackageInfo(String id, String name, String version, PackageCategory category) {
        this(id, name, version, category, "");
    }
}
