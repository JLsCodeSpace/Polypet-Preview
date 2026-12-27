package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** 角色包里每个动作的时间轴，供身体状态按动作名查询。创建后不再变化。 */
final class Clips {

    private final Map<String, Clip> clips;

    Clips(Map<String, Clip> clips) {
        this.clips = Map.copyOf(clips);
    }

    /** 读取角色包里全部动作的时间轴。 */
    static Clips of(CharacterPack character) {
        Objects.requireNonNull(character, "角色包");
        Map<String, Clip> clips = new HashMap<>();
        for (String action : character.actions()) {
            character.animation(action).ifPresent(animation -> clips.put(action, Clip.of(animation)));
        }
        return new Clips(clips);
    }

    /**
     * 取得某个动作的时间轴。
     *
     * @throws IllegalArgumentException 角色包没有这个动作
     */
    Clip get(String action) {
        Clip clip = action == null ? null : clips.get(action);
        if (clip == null) {
            throw new IllegalArgumentException("角色包没有动作 " + action);
        }
        return clip;
    }
}
