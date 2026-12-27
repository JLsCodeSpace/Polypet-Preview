package cn.edu.buaa.soft.polypet.plugin.character;

import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import javafx.geometry.Dimension2D;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 由精灵图切出的角色包。创建后不再变化，可以在任何线程上查询。
 *
 * <p>只由 {@link PackLoader} 根据校验过的 {@link PackManifest} 创建，因此必需的四个动作一定齐全。
 */
final class SpriteSheetPack implements CharacterPack {

    private final String displayName;
    private final Dimension2D cellSize;
    private final double baseline;
    private final Map<String, Animation> animations;

    SpriteSheetPack(String displayName, Dimension2D cellSize, double baseline, Map<String, Animation> animations) {
        this.displayName = Objects.requireNonNull(displayName, "显示名");
        this.cellSize = Objects.requireNonNull(cellSize, "格子尺寸");
        this.baseline = baseline;
        this.animations = Map.copyOf(animations);
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public Dimension2D cellSize() {
        return cellSize;
    }

    @Override
    public double baseline() {
        return baseline;
    }

    @Override
    public Set<String> actions() {
        return animations.keySet();
    }

    /** 没有这个动作（包括传入 {@code null}）时返回空。 */
    @Override
    public Optional<Animation> animation(String action) {
        return action == null ? Optional.empty() : Optional.ofNullable(animations.get(action));
    }
}
