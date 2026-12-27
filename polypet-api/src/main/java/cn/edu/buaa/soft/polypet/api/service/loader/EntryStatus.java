package cn.edu.buaa.soft.polypet.api.service.loader;

/**
 * 条目对用户展示的状态。
 *
 * <p>内核内部的瞬态（加载中、卸载中）不对外展示：快照总是在两次生命周期操作之间生成。
 */
public enum EntryStatus {
    /** 运行中。 */
    ACTIVE,
    /** 等待：有必需服务还没有提供方，缺哪些见 {@link EntryInfo#missingServices()}。 */
    PENDING,
    /** 故障：启动失败或运行中反复出错，原因见 {@link EntryInfo#failureReason()}。 */
    FAILED,
    /** 已停用：配置中 {@code disabled: true}。 */
    DISABLED
}
