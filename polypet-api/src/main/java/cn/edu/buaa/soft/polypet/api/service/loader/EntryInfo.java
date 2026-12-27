package cn.edu.buaa.soft.polypet.api.service.loader;

import java.util.List;
import java.util.Objects;

/**
 * 一个条目在某一时刻的只读快照，供插件中心显示。
 *
 * @param id              条目 id（{@code polypet.json} 中的 {@code id}）
 * @param pluginId        使用的插件 id（{@code plugin.json} 中的 {@code id}）
 * @param packageId       插件所在的包 id，对应 {@link PackageInfo#id()}。找不到插件时为空串
 * @param description     插件的简短说明（已按界面语言选好），可以为空串
 * @param essential       是否必需；必需条目不允许停用
 * @param provides        清单声明的服务名，没有时为空。提供同一服务的条目同时只能启用一个
 * @param status          当前状态
 * @param missingServices 尚未就绪的必需服务名。{@link EntryStatus#PENDING} 时至少一个；{@link EntryStatus#DISABLED}
 *                        时表示现在启用还缺什么，可以为空；其他状态为空
 * @param failureReason   一句用户看得懂的故障原因，详细堆栈见 {@code error.log}；仅 {@link EntryStatus#FAILED} 时非空
 */
public record EntryInfo(
        String id,
        String pluginId,
        String packageId,
        String description,
        boolean essential,
        List<String> provides,
        EntryStatus status,
        List<String> missingServices,
        String failureReason) {

    /**
     * 校验参数，并把两个服务名列表复制为不可变列表。
     *
     * @throws NullPointerException     任一引用参数为 {@code null}
     * @throws IllegalArgumentException 附加信息与状态不符：等待状态没有缺失服务、运行或故障状态却有缺失服务、
     *                                  缺失服务名为空白、故障状态没有原因，或非故障状态却有原因
     */
    public EntryInfo {
        Objects.requireNonNull(id, "条目 id 不能为 null");
        Objects.requireNonNull(pluginId, "插件 id 不能为 null");
        Objects.requireNonNull(packageId, "包 id 不能为 null");
        Objects.requireNonNull(description, "说明不能为 null，没有时用空串");
        provides = List.copyOf(provides);
        Objects.requireNonNull(status, "状态不能为 null");
        missingServices = List.copyOf(missingServices);
        Objects.requireNonNull(failureReason, "故障原因不能为 null，没有时用空串");
        if (status == EntryStatus.PENDING && missingServices.isEmpty()) {
            throw new IllegalArgumentException("等待状态必须列出缺失服务：" + id);
        }
        if ((status == EntryStatus.ACTIVE || status == EntryStatus.FAILED) && !missingServices.isEmpty()) {
            throw new IllegalArgumentException("运行和故障状态不能有缺失服务：" + id);
        }
        if (missingServices.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("缺失服务名不能为空白：" + id);
        }
        if ((status == EntryStatus.FAILED) == failureReason.isBlank()) {
            throw new IllegalArgumentException("故障状态必须有原因，其他状态不能有原因：" + id);
        }
    }

    /** 没有声明提供服务的条目。 */
    public EntryInfo(String id, String pluginId, String packageId, String description, boolean essential,
                     EntryStatus status, List<String> missingServices, String failureReason) {
        this(id, pluginId, packageId, description, essential, List.of(), status, missingServices, failureReason);
    }
}
