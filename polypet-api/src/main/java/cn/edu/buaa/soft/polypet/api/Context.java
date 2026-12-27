package cn.edu.buaa.soft.polypet.api;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 插件与外界交互的唯一入口。每个条目（配置文件中的一行）有自己的 Context，由内核在调用
 * {@link Plugin#apply} 时传入。
 *
 * <p><b>撤销规则：</b>凡是返回 {@link Disposable} 的方法，注册都挂在本条目名下；条目卸载
 * （停用、出错、依赖的服务消失）时，内核按注册的<b>逆序</b>自动撤销，插件也可以提前手动调用。
 * 从别处得到的 {@code Disposable} 要用 {@link #track} 挂上来。
 *
 * <p><b>线程：</b>除特别说明外，所有方法线程安全，可在任何线程调用。
 * 条目卸载后再调用注册类方法（{@code provide}、{@code effect}、{@code track}、{@code on}、定时器、{@code plugin}），
 * 注册会被立即撤销，并返回一个什么也不做的 {@code Disposable}。
 *
 * <p>监听器在本插件及其父插件的 apply 成功返回后生效，启动期间提交的普通 UI 任务和定时器随后按序安排。
 * 已停止的上下文忽略普通 emit，bail 和 waterfall 返回 null，waterfall 的 last 也会跳过。
 * 托管撤销函数仍可在当前线程分发事件并提交清理任务。
 *
 * <p><b>出错：</b>内核调用插件代码（监听器、定时任务、{@link #ui} 中的任务、撤销函数）抛出的异常
 * 都会被内核捕获并写入日志，不会传给调用方；同一条目短时间内反复出错时会被标为"故障"。
 * JavaFX 直接调用的代码（按钮的事件处理器、交给别的插件的菜单回调）不经过内核，
 * 出错时无法归到本条目名下，因此应当用 {@link #ui} 包一层：{@code button.setOnAction(e -> ctx.ui(this::save))}。
 */
public interface Context {

    // ———————————————— 服务 ————————————————

    /**
     * 取得一个必需服务。
     *
     * <p>该服务必须写在 {@code plugin.json} 的 {@code inject} 里；内核保证 {@code apply} 执行时它已就绪，
     * 服务消失时本条目会先被卸载，因此本方法不会返回 {@code null}。
     *
     * @throws IllegalStateException 该服务没有写在 {@code inject} 里（代码与清单不一致）
     */
    <T> T get(ServiceKey<T> key);

    /**
     * 取得一个可选服务，没有提供方时返回空。
     *
     * <p>该服务必须写在 {@code plugin.json} 的 {@code inject} 或 {@code optional} 里。
     * 可选服务出现或消失时，内核会重启本条目，所以在 {@code apply} 里取一次即可。
     *
     * @throws IllegalStateException 该服务没有写在 {@code inject} 或 {@code optional} 里
     */
    <T> Optional<T> find(ServiceKey<T> key);

    /**
     * 提供一项服务。等待该服务的其他条目随即开始启动。
     *
     * <p>返回的 {@code Disposable} 撤销时服务下线，注入了它的条目会被级联卸载并转为"等待"。
     *
     * @param service 服务实现，必须是 {@code key.type()} 的实例
     * @return 撤销该服务的 {@code Disposable}，已挂在本条目名下
     * @throws IllegalStateException    同名服务已由别的条目提供（例如 {@code input-windows} 与 {@code input-demo} 同时启用）
     * @throws IllegalArgumentException {@code service} 不是 {@code key.type()} 的实例
     */
    <T> Disposable provide(ServiceKey<T> key, T service);

    // ———————————————— effect ————————————————

    /**
     * 注册一个 effect：立即在当前线程执行 {@code body} 获取资源，把它返回的撤销函数挂在本条目名下。
     *
     * <p>线程、定时器、窗口、文件句柄、系统钩子都应通过它管理，保证卸载时被关闭。
     *
     * @return 撤销该 effect 的 {@code Disposable}
     * @throws IllegalStateException {@code body} 抛出异常（作为 cause）或返回 {@code null}；此时不登记任何东西
     */
    Disposable effect(EffectBody body);

    /**
     * 把从别处得到的 {@code Disposable}（如 {@link Slot#add} 的返回值）挂到本条目名下，卸载时自动撤销。
     *
     * <p>本方法不包装原句柄：它只负责在卸载时调用原句柄（此时其中直接提交的 {@code ui} 任务算清理任务）。
     * 插件提前手动调用返回值时，调用的就是原对象，内核看不到，清理保证由提供该句柄的服务负责（见 {@link Disposable}）。
     *
     * @param disposable 要托管的撤销函数；它可能被调用不止一次，必须幂等
     * @return 原样返回参数，便于链式书写
     */
    <D extends Disposable> D track(D disposable);

    /**
     * 挂载一个子插件，它随本条目一起卸载（先卸子，再卸父）。
     *
     * <p>子插件沿用本条目在 {@code plugin.json} 中声明的 {@code inject} 和 {@code optional}。
     * 子插件 {@code apply} 失败只让子插件进入"故障"并记录日志，不影响本条目。
     *
     * @param child  子插件实例
     * @param config 子插件的配置，可以为 {@code null}
     * @return 卸载该子插件的 {@code Disposable}
     */
    <C> Disposable plugin(Plugin<C> child, C config);

    // ———————————————— 事件 ————————————————

    /**
     * 监听广播事件。
     *
     * <p>监听器在发出事件的线程上同步执行（例如 {@code input/tap} 在输入插件的分发线程上），
     * 不要阻塞；要改界面必须经过 {@link #ui}。
     *
     * @return 取消监听的 {@code Disposable}
     */
    <P> Disposable on(EventKey<P> key, Consumer<P> listener);

    /**
     * 发出广播事件：在当前线程上按注册顺序依次调用全部监听器，全部执行完才返回。
     * 某个监听器抛异常只记录日志，不影响其余监听器。
     */
    <P> void emit(EventKey<P> key, P payload);

    /**
     * 先取得本次广播的监听器快照，再在调用线程执行一次条件判断。返回 true 的判断是发布起点；
     * 此后新注册的监听器不会收到本次事件。快照中仍有效的监听器按 {@link #emit} 的规则同步执行。
     * 条件与监听器均在事件总线的锁外执行；条件抛出的异常传回调用方。
     *
     * @return 条件是否放行，即使快照为空也执行判断
     */
    <P> boolean emitIf(EventKey<P> key, P payload, BooleanSupplier condition);

    /**
     * 监听认领式事件。返回非 {@code null} 表示认领，后面的监听器不再执行；返回 {@code null} 表示放行。
     *
     * @return 取消监听的 {@code Disposable}
     */
    <P, R> Disposable on(BailKey<P, R> key, Function<P, R> listener);

    /**
     * 发出认领式事件：在当前线程上按注册顺序询问监听器，返回第一个非 {@code null} 的结果。
     * 抛异常的监听器视为放行。
     *
     * @return 胜出的结果；没有监听器认领时返回 {@code null}
     */
    <P, R> R bail(BailKey<P, R> key, P payload);

    /**
     * 监听中间件式事件。只做观察时必须返回 {@code next.get()}（见 {@link Interceptor}）。
     *
     * @return 取消监听的 {@code Disposable}
     */
    <P, R> Disposable on(WaterfallKey<P, R> key, Interceptor<P, R> listener);

    /**
     * 发出中间件式事件：在当前线程上按注册顺序把监听器串成一条链，链的末端是 {@code last}。
     *
     * <p><b>最多执行一次：</b>交给每个监听器的 {@code next} 只会真正执行一次，结局（返回值或异常）被缓存，
     * 再次调用返回同一个值或抛出同一个异常。因此一次分发中，链上每个监听器和 {@code last} 都最多执行一次。
     *
     * <p><b>异常：</b>监听器自己抛出的异常记到该监听器的条目名下，然后：
     * <ul>
     *   <li>它还没调用 {@code next}：内核替它调用，采用该结果；</li>
     *   <li>它已调用 {@code next} 并拿到结果：采用缓存的结果；</li>
     *   <li>异常是从 {@code next} 里传上来的（下游失败）：不记到它名下，继续向上传递。</li>
     * </ul>
     * {@code last} 抛出的异常不记到任何监听器名下，原样从本方法抛出，由调用方处理并计入调用方条目。
     * 内核验收：
     * <ul>
     *   <li>有监听器短路（不调用 {@code next}，如游戏模式下 {@code input/filter} 直接返回 {@code false}）：
     *       它后面的监听器和 {@code last} 执行零次；</li>
     *   <li>链走到末端：{@code last} 恰好执行一次，即使途中的监听器在 {@code next} 前后抛异常、
     *       或 {@code last} 本身抛异常，也不重跑。</li>
     * </ul>
     *
     * @param last 所有监听器都调用 {@code next} 时得到的默认结果
     * @return 链头给出的结果
     * @throws RuntimeException {@code last} 抛出的异常，原样传出
     */
    <P, R> R waterfall(WaterfallKey<P, R> key, P payload, Supplier<R> last);

    // ———————————————— 运行环境 ————————————————

    /**
     * 返回所属配置条目的稳定 id。子插件沿用顶层条目 id，可用它请求启停自己的实例。
     * @throws UnsupportedOperationException 当前宿主未提供配置条目身份
     */
    default String entryId() {
        throw new UnsupportedOperationException("当前宿主未提供条目 id");
    }

    /** 本条目的日志，每条自动带上条目 id。 */
    Logger logger();

    /**
     * 本条目的持久化数据目录 {@code data/<条目 id>/}，每个实例独立；首次调用时创建。
     * 写文件请先写临时文件再原子替换。
     *
     * @throws java.io.UncheckedIOException 目录无法创建（无权限、磁盘满等）
     */
    Path dataDir();

    /**
     * 延迟执行一次任务。任务在内核的定时线程上执行，不要阻塞；要改界面请经过 {@link #ui}。
     *
     * @return 取消该定时器的 {@code Disposable}；任务执行后再调用也无害
     * @throws IllegalArgumentException {@code delay} 为负
     */
    Disposable setTimeout(Duration delay, Runnable task);

    /**
     * 按固定间隔重复执行任务，第一次在一个间隔之后。线程规则同 {@link #setTimeout}。
     *
     * @return 取消该定时器的 {@code Disposable}
     * @throws IllegalArgumentException {@code period} 不为正
     */
    Disposable setInterval(Duration period, Runnable task);

    /**
     * 把任务排到 JavaFX 线程上执行，立即返回（即使当前已在 JavaFX 线程上，也排队执行）。
     * 任务按提交顺序执行，抛出的异常记到本条目名下。
     *
     * <p><b>是否执行取决于由谁提交：</b>
     * <ul>
     *   <li><b>清理任务</b>：在内核执行撤销函数的过程中、由撤销函数直接提交的任务（如关闭窗口）。
     *       这里的撤销函数指由 ctx 的 {@code provide}、{@code effect}、{@code on}、定时器、{@code plugin}
     *       返回的 {@code Disposable}。不论是插件提前手动调用 {@code dispose()}，还是卸载时自动撤销，
     *       清理任务都一定执行，所以关闭窗口是可靠的。</li>
     *   <li><b>普通任务</b>：条目启动或运行期间提交的其他任务（如点击回调、刷新界面）。执行前检查本条目是否仍在运行，
     *       已停止则丢弃。例如点击"打开插件中心"后、任务执行前插件中心被停用，窗口不会再打开。</li>
     *   <li>卸载完成之后才提交的任务：直接丢弃。</li>
     * </ul>
     * 撤销函数若把工作再转交给别的线程、由那里调用 {@code ui}，就不算清理任务；所以要在撤销函数里直接调用 {@code ui}。
     *
     * <p>内核验收：
     * <ol>
     *   <li>运行期间提交 {@code open}，随后卸载，撤销函数提交 {@code close}：{@code open} 执行零次，{@code close} 执行一次；</li>
     *   <li>窗口已显示，插件手动撤销（撤销函数提交 {@code close}），随即被停用：窗口最终关闭，{@code close} 执行一次。</li>
     * </ol>
     */
    void ui(Runnable action);
}
