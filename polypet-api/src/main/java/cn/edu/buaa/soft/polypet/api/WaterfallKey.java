package cn.edu.buaa.soft.polypet.api;

import java.util.Objects;

/**
 * 中间件式事件（waterfall）的名字、载荷类型和结果类型。
 *
 * <p>每个监听器是一个 {@link Interceptor}，拿到载荷和 {@code next}：调用 {@code next.get()} 得到后续处理的结果，
 * 可以原样返回、改写后返回，或者不调用 {@code next} 直接返回（短路，否决后续所有处理）。
 * 例如 {@code InputSource.FILTER}：游戏模式下返回 {@code false} 吞掉敲击。
 * 用 {@link Context#on(WaterfallKey, Interceptor)} 监听，用 {@link Context#waterfall} 发出。
 *
 * @param name        事件名，形如 {@code 能力/动作}
 * @param payloadType 载荷类型
 * @param resultType  结果类型
 * @param <P>         载荷类型
 * @param <R>         结果类型
 */
public record WaterfallKey<P, R>(String name, Class<P> payloadType, Class<R> resultType) {

    /**
     * 校验参数。
     *
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 事件名格式不对
     */
    public WaterfallKey {
        KeyNames.requireEventName(name);
        Objects.requireNonNull(payloadType, "载荷类型不能为 null");
        Objects.requireNonNull(resultType, "结果类型不能为 null");
    }

    /**
     * 创建中间件式事件键：{@code WaterfallKey.of("input/filter", InputSignal.class, Boolean.class)}。
     *
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 事件名格式不对
     */
    public static <P, R> WaterfallKey<P, R> of(String name, Class<P> payloadType, Class<R> resultType) {
        return new WaterfallKey<>(name, payloadType, resultType);
    }
}
