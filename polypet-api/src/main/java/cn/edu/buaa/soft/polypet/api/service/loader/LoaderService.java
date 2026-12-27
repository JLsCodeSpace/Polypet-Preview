package cn.edu.buaa.soft.polypet.api.service.loader;

import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * 插件管理（服务名 {@code loader}），由内核提供，插件中心通过它工作。
 *
 * <p>它不暴露配置对象本身，只给出只读快照和"启停条目"这一项操作；修改会写回 {@code polypet.json}。
 * 查询方法可在任何线程调用，返回不可变快照。
 */
public interface LoaderService {

    /** 服务键。 */
    ServiceKey<LoaderService> KEY = ServiceKey.of("loader", LoaderService.class);

    /**
     * 某个条目的状态变化后发出，载荷是该条目变化后的快照。
     * 在内核线程上分发：监听器不要阻塞，改界面要经过 {@code ctx.ui}。
     *
     * <p>故障提示也靠它：插件中心收到 {@code status} 为 {@link EntryStatus#FAILED} 的快照时，
     * 向用户弹出一句提示（内容取 {@link EntryInfo#failureReason()}）。事件不会补发，
     * 所以插件中心要在<b>同一次 {@code apply} 里</b>先读 {@link #entries()}、提示已经故障的条目，紧接着注册本事件的监听。
     * {@code apply} 和本事件都在内核线程上串行执行，两步之间不会有状态变化，因此不会漏报；弹提示再交给 {@code ctx.ui}。
     */
    EventKey<EntryInfo> CHANGED = EventKey.of("loader/changed", EntryInfo.class);

    /** 已加载的全部插件包，按包 id 排序。 */
    List<PackageInfo> packages();

    /** 全部条目，按 {@code polypet.json} 中的顺序。 */
    List<EntryInfo> entries();

    /**
     * 启用或停用一个条目。
     *
     * <p>参数在调用时立即校验；真正的启停排到内核线程上执行并写回 {@code polypet.json}，本方法立即返回，
     * 运行状态变化通过 {@link #CHANGED} 通知。重复请求保留现有状态，有待保存的更改时会再次写盘。
     * 写入失败会记录日志，重启时使用最近成功保存的配置。需要显示保存结果时使用 {@link #setEnabledAsync}。
     *
     * <p>同一服务只能有一个提供方。启用停用中的条目时，清单声明提供同一服务的其他条目会先自动停用，并随本次请求一起保存，
     * 例如从一个角色换成另一个。对方是必需条目时本次请求失败并记入日志，双方都保持原状。
     *
     * @param entryId 条目 id
     * @param enabled {@code true} 启用，{@code false} 停用
     * @throws IllegalArgumentException 没有这个条目
     * @throws IllegalStateException    试图停用必需条目（{@link EntryInfo#essential()} 为 {@code true}）
     */
    void setEnabled(String entryId, boolean enabled);

    /**
     * 按请求顺序执行启停并反馈保存结果。参数校验与 {@link #setEnabled} 相同。
     * 运行变更失败时异步结果携带异常，写盘失败时返回当前快照及 saved=false。
     * 界面可用相同参数重试。旧服务实现通过异常结果表明尚未支持反馈。
     */
    default CompletionStage<EnableResult> setEnabledAsync(String entryId, boolean enabled) {
        return CompletableFuture.failedStage(new UnsupportedOperationException("此加载服务未提供启停保存结果"));
    }
}
