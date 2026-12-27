package cn.edu.buaa.soft.polypet.api;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 服务名与事件名的格式校验，供各个键类型的构造器共用（包内可见，不属于对插件公开的 API）。
 */
final class KeyNames {

    private static final Pattern SERVICE = Pattern.compile("[a-z][a-z0-9-]*");
    private static final Pattern EVENT = Pattern.compile("[a-z][a-z0-9-]*/[a-z][a-z0-9-]*");

    private KeyNames() {
    }

    /** 校验服务名，如 {@code input}、{@code plugin-center}。 */
    static void requireServiceName(String name) {
        Objects.requireNonNull(name, "服务名不能为 null");
        if (!SERVICE.matcher(name).matches()) {
            throw new IllegalArgumentException("服务名只能由小写字母、数字和连字符组成，且以字母开头：" + name);
        }
    }

    /** 校验事件名，必须是 {@code 能力/动作}，如 {@code input/tap}。 */
    static void requireEventName(String name) {
        Objects.requireNonNull(name, "事件名不能为 null");
        if (!EVENT.matcher(name).matches()) {
            throw new IllegalArgumentException("事件名必须形如 \"能力/动作\"（小写字母、数字、连字符）：" + name);
        }
    }
}
