package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.character.Frame;
import javafx.geometry.Dimension2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.WritableImage;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 测试用角色包：每个动作由若干帧时长（毫秒）组成，图片是 1 × 1 的空图。
 * 默认带四个必需动作：idle 两帧各 100 ms 并带闭眼帧，三个敲击动作各一帧；{@code wave} 三帧各 100 ms。
 */
final class FakePack implements CharacterPack {

    private static final WritableImage PIXEL = new WritableImage(1, 1);

    private final Map<String, Animation> animations = new HashMap<>();

    FakePack() {
        add(IDLE, true, 100, 100);
        add(TAP_READY, false, 50);
        add(TAP_LEFT, false, 50);
        add(TAP_RIGHT, false, 50);
        add("wave", false, 100, 100, 100);
    }

    /** 加一个动作；{@code blink} 为真时带等长的闭眼帧。 */
    FakePack add(String action, boolean blink, long... millis) {
        List<Frame> frames = new ArrayList<>();
        for (long each : millis) {
            frames.add(new Frame(PIXEL, new Rectangle2D(0, 0, 1, 1), Duration.ofMillis(each)));
        }
        animations.put(action, new Animation(frames, blink ? frames : List.of(), true));
        return this;
    }

    @Override
    public String displayName() {
        return "测试角色";
    }

    @Override
    public Dimension2D cellSize() {
        return new Dimension2D(192, 208);
    }

    @Override
    public double baseline() {
        return 203;
    }

    @Override
    public Set<String> actions() {
        return Set.copyOf(animations.keySet());
    }

    @Override
    public Optional<Animation> animation(String action) {
        return Optional.ofNullable(animations.get(action));
    }
}
