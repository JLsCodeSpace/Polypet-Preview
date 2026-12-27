package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterRenderer;
import cn.edu.buaa.soft.polypet.api.service.character.RealtimeCharacterPack;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import javafx.geometry.Dimension2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 打开真实的桌宠窗口检查外观替换：窗口和插槽保留，撤销后恢复原来的画法，旧的绘制资源只释放一次。 */
class PetAppearanceTest {

    @TempDir
    private Path directory;

    @Test
    void swapsOnlyTheDrawingLayerAndUndoRestoresTheOriginal() throws Exception {
        FxThread.run(() -> {
            var ctx = new FakeContext().with(CharacterPack.KEY, new FakePack()).dataDir(directory);
            new PetWindowPlugin().apply(ctx, null);
            Pet pet = (Pet) ctx.provided.get(Pet.KEY);
            var badge = new Label("计数");
            pet.hud().add(badge);
            ctx.runUi();
            Stage stage = (Stage) badge.getScene().getWindow();
            Node original = drawing(badge);
            assertEquals("Polypet · 测试角色", stage.getTitle());

            var look = new Look(new FakePack());
            Disposable undo = pet.changeAppearance(look);
            ctx.runUi();
            assertSame(stage, badge.getScene().getWindow());
            assertTrue(stage.isShowing());
            assertEquals("Polypet · 实时外观", stage.getTitle());
            assertSame(drawing(badge), look.drawing.getParent());

            undo.dispose();
            undo.dispose();
            ctx.runUi();
            assertSame(stage, badge.getScene().getWindow());
            assertEquals("Polypet · 测试角色", stage.getTitle());
            assertEquals(original.getClass(), drawing(badge).getClass());
            assertEquals(1, look.closed);

            pet.changeAppearance(look);
            ctx.runUi();
            ctx.close();
            ctx.runUi();
            assertEquals(2, look.closed, "桌宠窗口关闭时也要释放实时绘制");
            assertTrue(ctx.errors.isEmpty(), ctx.errors::toString);
        });
    }

    @Test
    void failingRendererFallsBackToTheFramesOfTheLook() throws Exception {
        FxThread.run(() -> {
            var ctx = new FakeContext().with(CharacterPack.KEY, new FakePack()).dataDir(directory);
            new PetWindowPlugin().apply(ctx, null);
            Pet pet = (Pet) ctx.provided.get(Pet.KEY);
            var badge = new Label("计数");
            pet.hud().add(badge);
            ctx.runUi();

            var look = new Look(new FakePack());
            look.broken = true;
            pet.changeAppearance(look);
            ctx.runUi();

            assertTrue(((Stage) badge.getScene().getWindow()).isShowing());
            assertNull(look.drawing.getParent());
            assertNotNull(drawing(badge));
            assertEquals(1, ctx.errors.size());
            ctx.close();
            ctx.runUi();
        });
    }

    /** 桌宠内容的最底层就是绘制层，插槽层在最上面。 */
    private static Node drawing(Node badge) {
        return ((Pane) badge.getParent().getParent()).getChildren().getFirst();
    }

    private static final class Look implements RealtimeCharacterPack {
        private final FakePack frames;
        private final Group drawing = new Group();
        private boolean broken;
        private int closed;

        private Look(FakePack frames) {
            this.frames = frames;
        }

        @Override
        public CharacterRenderer createRenderer() {
            return new CharacterRenderer() {
                @Override
                public Node node() {
                    return drawing;
                }

                @Override
                public boolean render(String action, int frame, boolean eyesClosed, long now) {
                    if (broken) {
                        throw new IllegalStateException("模拟绘制出错");
                    }
                    return true;
                }

                @Override
                public void close() {
                    closed++;
                    ((Pane) drawing.getParent()).getChildren().remove(drawing);
                }
            };
        }

        @Override
        public String displayName() {
            return "实时外观";
        }

        @Override
        public Dimension2D cellSize() {
            return frames.cellSize();
        }

        @Override
        public double baseline() {
            return frames.baseline();
        }

        @Override
        public Set<String> actions() {
            return frames.actions();
        }

        @Override
        public Optional<Animation> animation(String action) {
            return frames.animation(action);
        }
    }
}
