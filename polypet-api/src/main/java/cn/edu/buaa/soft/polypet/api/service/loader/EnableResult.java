package cn.edu.buaa.soft.polypet.api.service.loader;

import java.util.Objects;

/** 一次启停请求完成时的运行快照，以及当时的配置是否已成功保存。 */
public record EnableResult(EntryInfo entry, boolean saved) {
    /** 运行状态包含等待、故障等结果。保存失败后可用相同参数重试。 */
    public EnableResult {
        Objects.requireNonNull(entry, "条目快照");
    }
}
