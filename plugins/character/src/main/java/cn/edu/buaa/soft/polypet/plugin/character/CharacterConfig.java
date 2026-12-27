package cn.edu.buaa.soft.polypet.plugin.character;

import java.util.regex.Pattern;

/**
 * {@code character} 条目的配置：使用哪个角色包。
 *
 * <p>角色包随插件 jar 发布，位于本包资源的 {@code packs/<pack>/} 下。名称只允许小写字母、数字和单个连字符，
 * 因此配置无法借 {@code ../} 之类的写法读到别处的资源。
 *
 * @param pack 角色包名；省略时为 {@value #DEFAULT_PACK}
 */
public record CharacterConfig(String pack) {

    /** 默认角色包：士小信。 */
    public static final String DEFAULT_PACK = "shi-xiao-xin";

    private static final Pattern NAME = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    /**
     * 补默认值并校验包名。
     *
     * @throws IllegalArgumentException 包名含有不允许的字符
     */
    public CharacterConfig {
        if (pack == null) {
            pack = DEFAULT_PACK;
        }
        if (!NAME.matcher(pack).matches()) {
            throw new IllegalArgumentException("角色包名只能由小写字母、数字和连字符组成");
        }
    }
}
