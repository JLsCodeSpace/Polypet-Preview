package cn.edu.buaa.soft.polypet.api.service.input;

import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.WaterfallKey;

/**
 * 输入能力（服务名 {@code input}）：用户每按一下键盘或鼠标，就发出一次敲击事件。
 *
 * <p>本接口没有方法，它是"输入能力存在"的令牌：消费方在 {@code plugin.json} 里 {@code inject: ["input"]}，
 * 就能在没有输入源时显示"等待 input 服务"，并在输入源停用时被级联停下。敲击本身走下面三个事件。
 * 提供方：{@code input-windows}（全局钩子）、{@code input-demo}（自动敲击），二者同一时间只能启用一个。
 *
 * <p><b>提供方必须遵守：</b>
 * <ol>
 *   <li>钩子回调线程只把事件放进队列就立即返回，由自己的分发线程（用 effect 管理）发出事件；</li>
 *   <li>按下时先 {@code ctx.waterfall(FILTER, signal, () -> true)}，结果为 {@code true} 才 {@code emit(TAP, …)}；</li>
 *   <li>松开时不再过滤，<b>只给已放行的按下</b>发出 {@code RELEASE}；被过滤掉的按下，其松开也不发出。
 *       为此提供方在内部记住哪些键已放行，这份记录不得离开提供方；</li>
 *   <li>每个信号的 {@link InputSignal#held()} 填"本事件之后仍按住的已放行按键数"，取自上面那份记录的大小；
 *       过滤时填假设放行后的数量；</li>
 *   <li>按住不放产生的系统重复按键不上报；</li>
 *   <li>不记录、不输出、不传递具体键值。</li>
 * </ol>
 *
 * <p>因此对消费方来说，{@code TAP} 与 {@code RELEASE} 一一配对。判断是否全部松开时<b>直接看 {@code held() == 0}</b>
 * （例如桌宠据此抬鳍），不要自己计数：消费方可能在用户按住键时才启用，只看到后半段事件，自己数会出错。
 * 钩子失效或提供方停用时可能丢失松开，消费方应有超时兜底，不要永远停在按下的状态。
 *
 * <p>三个事件都在提供方的分发线程上同步分发：监听器不要阻塞，改界面要经过 {@code ctx.ui}。
 */
public interface InputSource {

    /** 服务键。 */
    ServiceKey<InputSource> KEY = ServiceKey.of("input", InputSource.class);

    /** 一次按下（已通过 {@link #FILTER}）。 */
    EventKey<InputSignal> TAP = EventKey.of("input/tap", InputSignal.class);

    /** 一次松开，只针对已经发出过 {@link #TAP} 的按下，与它一一配对。 */
    EventKey<InputSignal> RELEASE = EventKey.of("input/release", InputSignal.class);

    /**
     * 按下前的过滤链：仅 {@code Boolean.TRUE} 放行。返回 {@code false} 或 {@code null} 时跳过本次敲击及配对松开。
     * 例如游戏模式或桌宠右键菜单打开时返回 {@code false}；只观察的监听器必须返回 {@code next.get()}。
     */
    WaterfallKey<InputSignal, Boolean> FILTER = WaterfallKey.of("input/filter", InputSignal.class, Boolean.class);
}
