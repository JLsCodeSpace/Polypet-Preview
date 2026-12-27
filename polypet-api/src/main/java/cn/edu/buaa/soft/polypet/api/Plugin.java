package cn.edu.buaa.soft.polypet.api;

/**
 * 一个插件。插件在 {@link #apply} 里通过 {@link Context} 注册它贡献的一切：提供服务、监听事件、
 * 打开窗口、往插槽里加内容……卸载时内核自动撤销这些注册，插件不需要写"停止"方法。
 *
 * <p><b>实现要求：</b>
 * <ul>
 *   <li>类需要 public 无参构造器；内核为配置文件里的<b>每个条目</b>新建一个实例，
 *       因此可以用实例字段保存状态，但不要用 {@code static} 字段保存状态或单例。</li>
 *   <li>实现类应直接写成 {@code implements Plugin<具体配置类型>}：内核通过反射读取这个类型参数，
 *       再用 Jackson 把 {@code polypet.json} 中该条目的 {@code config} 反序列化成它。</li>
 *   <li>配置类型通常是一个 record，在紧凑构造器里补默认值、做校验；没有配置时写 {@code Plugin<Void>}，
 *       此时 {@code config} 为 {@code null}。</li>
 * </ul>
 *
 * @param <C> 配置类型
 */
public interface Plugin<C> {

    /**
     * 启动插件。在内核线程上调用，此时 {@code plugin.json} 里 {@code inject} 声明的服务都已就绪。
     *
     * <p>必须尽快返回：耗时工作（加载大文件、网络请求）放到后台线程，并用 {@link Context#effect} 管理关闭；
     * 界面操作经 {@link Context#ui} 转到 JavaFX 线程。
     *
     * @param ctx    本条目的上下文，插件与外界交互的唯一入口
     * @param config 本条目的配置；无配置时为 {@code null}
     * @throws Exception 启动失败。内核会记录到 {@code error.log}，把条目标为"故障"，
     *                   并撤销本次已经注册的一切；其他插件不受影响
     */
    void apply(Context ctx, C config) throws Exception;
}
