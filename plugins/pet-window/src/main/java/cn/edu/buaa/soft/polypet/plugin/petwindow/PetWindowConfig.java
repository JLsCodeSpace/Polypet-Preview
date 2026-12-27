package cn.edu.buaa.soft.polypet.plugin.petwindow;

/**
 * {@code pet-window} 条目的配置。
 *
 * @param scale 桌宠的显示倍数，相对角色包的格子尺寸；省略时为 {@value #DEFAULT_SCALE}
 */
public record PetWindowConfig(Double scale) {

    /** 默认按角色包原尺寸显示。 */
    public static final double DEFAULT_SCALE = 1.0;
    /** 允许的最小倍数。 */
    public static final double MIN_SCALE = 0.5;
    /** 允许的最大倍数。 */
    public static final double MAX_SCALE = 2.0;

    /**
     * 补默认值并校验范围。
     *
     * @throws IllegalArgumentException 倍数不在 {@value #MIN_SCALE} 到 {@value #MAX_SCALE} 之间
     */
    public PetWindowConfig {
        if (scale == null) {
            scale = DEFAULT_SCALE;
        }
        if (!(scale >= MIN_SCALE && scale <= MAX_SCALE)) {
            throw new IllegalArgumentException("scale 必须在 " + MIN_SCALE + " 到 " + MAX_SCALE + " 之间");
        }
    }
}
