package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.service.character.*;
import javafx.geometry.Dimension2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class RealtimeSpriteTest {
    private final FakeContext ctx = new FakeContext();
    private final Pose idle = new Pose("idle", 0, false);

    @Test void resizableNodeReceivesCellSizeBeforeFirstRender() {
        var frames = new FakePack();
        var pane = new Pane();
        pane.setPrefSize(12, 34);
        var view = new SpriteView(new Pack(frames, () -> new CharacterRenderer() {
            public Node node() { return pane; }
            public boolean render(String action, int frame, boolean closed, long now) {
                assertEquals(frames.cellSize().getWidth(), pane.getWidth());
                assertEquals(frames.cellSize().getHeight(), pane.getHeight());
                return action.equals("idle");
            }
        }), ctx.logger());
        var root = (Pane) view.node();
        view.show(idle, 0);
        root.autosize();
        root.layout();
        assertTrue(pane.isVisible());
        assertFalse(root.getChildren().getFirst().isVisible());
        view.show(new Pose("wave", 1, false), 1);
        assertFalse(pane.isVisible());
        view.show(idle, 2);
        assertTrue(pane.isVisible());
        assertTrue(ctx.errors.isEmpty());
        view.close();
    }

    private record Pack(FakePack frames, Supplier<CharacterRenderer> factory) implements RealtimeCharacterPack {
        public CharacterRenderer createRenderer() { return factory.get(); }
        public String displayName() { return frames.displayName(); }
        public Dimension2D cellSize() { return frames.cellSize(); }
        public double baseline() { return frames.baseline(); }
        public Set<String> actions() { return frames.actions(); }
        public Optional<Animation> animation(String action) { return frames.animation(action); }
    }

    private static final class Probe implements CharacterRenderer {
        final Group node = new Group();
        int ticks, taps, closes;
        boolean fail;
        public Node node() { return node; }
        public boolean render(String action, int frame, boolean closed, long now) {
            if (fail) throw new IllegalStateException("模拟绘制出错");
            ticks++;
            return action.equals("idle");
        }
        public void tap(String action, long now) { taps++; }
        public void close() { closes++; }
    }

    @Test void originalPackKeepsImageView() {
        var view = new SpriteView(new FakePack(), ctx.logger());
        view.show(idle, 0);
        assertNotNull(assertInstanceOf(ImageView.class, view.node()).getImage());

        view.close();
    }

    @Test void samePoseTicksAndShortPressSurvivesBetweenFrames() {
        var probe = new Probe();
        var view = new SpriteView(new Pack(new FakePack(), () -> probe), ctx.logger());
        var layer = assertInstanceOf(Pane.class, view.node());
        var image = (ImageView) layer.getChildren().getFirst();
        view.show(idle, 0);
        view.tap("tap-left", 1);
        view.show(idle, 2);
        assertEquals(1, probe.taps);
        assertEquals(2, probe.ticks);
        assertFalse(image.isVisible());
        view.show(new Pose("wave", 2, false), 3);
        assertFalse(probe.node.isVisible());
        assertTrue(image.isVisible());
        assertNotNull(image.getImage());
        view.show(idle, 4);
        assertTrue(probe.node.isVisible());
        assertFalse(image.isVisible());
        view.close();
        view.close();
        assertEquals(1, probe.closes);
    }

    @Test void failureReleasesOnceAndKeepsRenderingFrames() {
        var probe = new Probe();
        var view = new SpriteView(new Pack(new FakePack(), () -> probe), ctx.logger());
        view.show(idle, 0);
        probe.fail = true;
        view.show(idle, 1);
        view.show(new Pose("wave", 1, false), 2);

        var image = (ImageView) ((Pane) view.node()).getChildren().getFirst();
        assertTrue(image.isVisible());
        assertNotNull(image.getImage());
        assertNull(probe.node.getParent());
        assertEquals(1, ctx.errors.size());
        view.close();
        assertEquals(1, probe.closes);
    }

    @Test void creationFailureStillDisplaysOriginal() {
        var view = new SpriteView(new Pack(new FakePack(), () -> {
            throw new IllegalStateException("无法初始化");
        }), ctx.logger());
        view.show(idle, 0);
        assertNotNull(assertInstanceOf(ImageView.class, view.node()).getImage());
        assertEquals(1, ctx.errors.size());
    }
}
