package cn.edu.buaa.soft.polypet.api;

import java.util.Objects;

/**
 * 认领式事件（bail）的名字、载荷类型和结果类型：按注册顺序逐个询问监听器，
 * 第一个返回非 {@code null} 的结果胜出，后面的监听器不再执行。
 *
 * <p>典型用法是"谁先认领谁处理"，例如 {@code Pet.CLICK}：点击桌宠时，表情插件返回 {@code TRUE} 表示由它处理。
 * 用 {@link Context#on(BailKey, java.util.function.Function)} 监听，用 {@link Context#bail} 发出。
 *
 * @param name        事件名，形如 {@code 能力/动作}
 * @param payloadType 载荷类型
 * @param resultType  结果类型
 * @param <P>         载荷类型
 * @param <R>         结果类型
 */
public record BailKey<P, R>(String name, Class<P> payloadType, Class<R> resultType) {

    /**
     * 校验参数。
     *
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 事件名格式不对
     */
    public BailKey {
        KeyNames.requireEventName(name);
        Objects.requireNonNull(payloadType, "载荷类型不能为 null");
        Objects.requireNonNull(resultType, "结果类型不能为 null");
    }

    /**
     * 创建认领式事件键：{@code BailKey.of("pet/click", PetClick.class, Boolean.class)}。
     *
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 事件名格式不对
     */
    public static <P, R> BailKey<P, R> of(String name, Class<P> payloadType, Class<R> resultType) {
        return new BailKey<>(name, payloadType, resultType);
    }
}
