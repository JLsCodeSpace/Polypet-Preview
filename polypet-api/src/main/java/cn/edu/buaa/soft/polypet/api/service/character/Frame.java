package cn.edu.buaa.soft.polypet.api.service.character;

import java.time.Duration;
import java.util.Objects;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;

/**
 * 动画中的一帧：精灵图上的一个格子，以及它显示多久。
 *
 * <p>同一角色包的帧通常共享同一张 {@code sheet}，绘制时用 {@code ImageView.setViewport(viewport)} 截取，
 * 不必把精灵图切成小图。
 *
 * @param sheet    精灵图
 * @param viewport 本帧在精灵图上的区域（像素）
 * @param duration 本帧显示的时长，必须为正
 */
public record Frame(Image sheet, Rectangle2D viewport, Duration duration) {

    /**
     * 校验参数。
     *
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException {@code duration} 不为正
     */
    public Frame {
        Objects.requireNonNull(sheet, "精灵图不能为 null");
        Objects.requireNonNull(viewport, "帧区域不能为 null");
        Objects.requireNonNull(duration, "帧时长不能为 null");
        if (duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException("帧时长必须为正：" + duration);
        }
    }
}
