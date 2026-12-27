package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterRenderer;
import cn.edu.buaa.soft.polypet.api.service.character.RealtimeCharacterPack;
import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.character.Frame;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.image.ImageView;

import java.util.List;
import java.util.Objects;

/**
 * 优先使用角色提供的实时绘制策略。普通角色、未覆盖的动作或绘制出错时使用精灵图。
 * 只在 JavaFX 线程上使用。
 */
final class SpriteView {

    private final CharacterPack character;
    private final ImageView image = new ImageView();
    private Pose shown;

    private final Logger log;
    private final Node root;
    private CharacterRenderer renderer;
    private Node live;

    SpriteView(CharacterPack character, Logger log) {
        this.character = Objects.requireNonNull(character, "角色包");
        this.log = log;
        image.setSmooth(true);
        root = character instanceof RealtimeCharacterPack pack ? createLayer(pack) : image;
    }

    private Node createLayer(RealtimeCharacterPack pack) {
        try {
            renderer = pack.createRenderer();
            Node candidate = Objects.requireNonNull(renderer.node());
            if (candidate.getParent() != null || candidate.getScene() != null) {
                throw new IllegalArgumentException("实时角色节点已被使用");
            }
            live = candidate;
            // 固定格子尺寸，避免呼吸和抬翅改变布局中心或计数条的位置。
            var layer = new Pane(image, live);
            layer.setPrefSize(pack.cellSize().getWidth(), pack.cellSize().getHeight());
            live.setManaged(false);
            // 非托管的 Pane 等节点不会自动参与布局，由窗口按原始格子分配一次尺寸。
            if (live.isResizable()) live.resize(pack.cellSize().getWidth(), pack.cellSize().getHeight());
            live.setMouseTransparent(true);
            return layer;
        } catch (RuntimeException failure) {
            fallback(failure);
            return image;
        }
    }

    Node node() {
        return root;
    }

    void tap(String action, long now) {
        if (renderer == null) return;
        try {
            renderer.tap(action, now);
        } catch (RuntimeException failure) {
            fallback(failure);
        }
    }

    void close() {
        if (renderer == null) return;
        var current = renderer;
        renderer = null;
        try {
            current.close();
        } catch (RuntimeException failure) {
            log.warn("实时角色释放失败", failure);
        }
    }

    private void fallback(RuntimeException failure) {
        log.error("实时角色绘制失败，已切换到帧动画", failure);
        close();
        if (live != null && live.getParent() instanceof Pane layer) layer.getChildren().remove(live);
        live = null;
        image.setVisible(true);
    }

    void show(Pose pose, long now) {
        // 相同姿态仍需推进呼吸和物理模拟，只有精灵图可以跳过重复帧。
        if (renderer != null) {
            try {
                boolean rendered = renderer.render(pose.action(), pose.frame(), pose.eyesClosed(), now);
                live.setVisible(rendered);
                image.setVisible(!rendered);
                if (rendered) return;
            } catch (RuntimeException failure) {
                fallback(failure);
            }
        }
        if (pose.equals(shown)) {
            return;
        }
        shown = pose;
        Animation animation = character.animation(pose.action())
                .or(() -> character.animation(CharacterPack.IDLE))
                .orElseThrow(() -> new IllegalStateException("角色包缺少待机动作"));
        List<Frame> frames = pose.eyesClosed() && animation.hasBlinkFrames() ? animation.blinkFrames() : animation.frames();
        Frame frame = frames.get(Math.min(pose.frame(), frames.size() - 1));
        image.setImage(frame.sheet());
        image.setViewport(frame.viewport());
    }
}
