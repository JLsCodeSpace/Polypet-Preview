package cn.edu.buaa.soft.polypet.kernel.config;

import cn.edu.buaa.soft.polypet.api.Plugin;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.List;

/**
 * 将条目的 JSON 转换为插件声明的配置类型。
 *
 * <p>依赖倒转：入口只依赖 Plugin 接口与类型参数，新增配置类型由插件自行定义。
 */
public final class PluginConfigReader {

    private PluginConfigReader() {
    }

    /** 按直接声明的 Plugin&lt;C&gt; 绑定配置。省略配置时使用空对象，Void 始终接收 null。 */
    public static Object resolve(Plugin<?> plugin, Object config) {
        for (Type declared : plugin.getClass().getGenericInterfaces()) {
            if (declared instanceof ParameterizedType parameterized && parameterized.getRawType() == Plugin.class) {
                return convert(parameterized.getActualTypeArguments()[0], config);
            }
        }
        throw new IllegalArgumentException("入口类必须直接实现 Plugin<具体配置类型>");
    }

    private static Object convert(Type type, Object config) {
        if (type == Void.class) {
            return null;
        }
        if (config != null && !(config instanceof JsonNode)) {
            throw new IllegalArgumentException("插件配置必须来自 JSON");
        }
        JsonNode node = (JsonNode) config;
        if (node == null || node.isNull()) {
            node = ConfigJson.MAPPER.createObjectNode();
        }
        try {
            return ConfigJson.MAPPER.treeToValue(node, ConfigJson.MAPPER.constructType(type));
        } catch (JacksonException invalid) {
            // 只使用结构化的字段路径和类型。原始异常及其消息可能包含配置值。
            throw new IllegalArgumentException(describeError(invalid, type));
        }
    }

    private static String describeError(JacksonException invalid, Type configType) {
        String path = fieldPath(invalid.getPath());
        String location = path.isEmpty() ? "配置根节点" : "字段 " + path;
        String prefix = "插件配置无效：" + location;
        if (invalid instanceof UnrecognizedPropertyException) {
            return prefix + " 未定义";
        }
        if (invalid instanceof MismatchedInputException mismatch && mismatch.getTargetType() != null) {
            Class<?> expected = mismatch.getTargetType();
            return prefix + " 应为" + (expected == String.class ? "字符串" : " " + expected.getSimpleName());
        }
        return prefix + " 未通过校验，请检查 " + configType.getTypeName() + " 的配置";
    }

    private static String fieldPath(List<JacksonException.Reference> references) {
        StringBuilder path = new StringBuilder();
        for (var reference : references) {
            if (reference.getPropertyName() != null) {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(reference.getPropertyName());
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.toString();
    }
}
