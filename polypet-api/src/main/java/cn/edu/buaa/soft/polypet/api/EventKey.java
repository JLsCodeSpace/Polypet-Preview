package cn.edu.buaa.soft.polypet.api;

import java.util.Objects;

/**
 * 广播事件（emit）的名字和载荷类型：发出后所有监听器按注册顺序依次收到，没有返回值。
 *
 * <p>作为常量定义在相关服务接口上，例如 {@code InputSource.TAP}。用 {@link Context#on(EventKey, java.util.function.Consumer)}
 * 监听，用 {@link Context#emit} 发出。两个键当且仅当名字和载荷类型都相同时相等。
 *
 * @param name        事件名，形如 {@code 能力/动作}，如 {@code input/tap}
 * @param payloadType 载荷类型，一般是 {@code polypet-api} 中的 record
 * @param <P>         载荷类型
 */
public record EventKey<P>(String name, Class<P> payloadType) {

    /**
     * 校验参数。
     *
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 事件名格式不对
     */
    public EventKey {
        KeyNames.requireEventName(name);
        Objects.requireNonNull(payloadType, "载荷类型不能为 null");
    }

    /**
     * 创建事件键：{@code EventKey.of("input/tap", InputSignal.class)}。
     *
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 事件名格式不对
     */
    public static <P> EventKey<P> of(String name, Class<P> payloadType) {
        return new EventKey<>(name, payloadType);
    }
}
