package cn.edu.buaa.soft.polypet.api;

import java.util.Objects;

/**
 * 服务的名字和类型。插件凭它提供服务（{@link Context#provide}）或取得服务（{@link Context#get}）。
 *
 * <p>每个服务键作为常量定义在服务接口上，例如 {@code Pet.KEY}。{@code name} 与 {@code plugin.json}
 * 里 {@code inject}、{@code optional}、{@code provides} 中写的名字一致。两个键当且仅当名字和类型都相同时相等。
 *
 * @param name 服务名：小写字母、数字和连字符，以字母开头，如 {@code input}
 * @param type 服务接口的类型，内核用它检查提供的对象是否真的实现了该接口
 * @param <T>  服务接口
 */
public record ServiceKey<T>(String name, Class<T> type) {

    /**
     * 校验参数。
     *
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 服务名格式不对
     */
    public ServiceKey {
        KeyNames.requireServiceName(name);
        Objects.requireNonNull(type, "服务类型不能为 null");
    }

    /**
     * 创建服务键，写法比构造器更短：{@code ServiceKey.of("pet", Pet.class)}。
     *
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 服务名格式不对
     */
    public static <T> ServiceKey<T> of(String name, Class<T> type) {
        return new ServiceKey<>(name, type);
    }
}
