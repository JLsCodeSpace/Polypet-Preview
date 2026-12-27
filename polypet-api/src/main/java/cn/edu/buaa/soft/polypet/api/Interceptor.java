package cn.edu.buaa.soft.polypet.api;

import java.util.function.Supplier;

/**
 * waterfall 事件的监听器（中间件）。
 *
 * <p><b>纪律：</b>只做观察、不想改变结果的监听器必须返回 {@code next.get()}；不调用 {@code next}
 * 就等于否决了排在后面的所有监听器和最终的默认结果。
 *
 * @param <P> 载荷类型
 * @param <R> 结果类型
 */
@FunctionalInterface
public interface Interceptor<P, R> {

    /**
     * 处理一次 waterfall。在发出该事件的线程上同步执行，不要阻塞。
     *
     * @param payload 事件载荷
     * @param next    调用它得到后续监听器（以及最终默认值）的结果；后续链只执行一次，重复调用返回同一结果或抛出同一异常
     * @return 本监听器给出的结果
     */
    R intercept(P payload, Supplier<R> next);
}
