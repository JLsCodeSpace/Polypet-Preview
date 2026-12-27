package cn.edu.buaa.soft.polypet.plugin.character;

import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.character.Frame;
import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackLoaderTest {

    private static final int RED = 0xFFFF0000;

    /** 四个必需动作；idle 带闭眼帧，tap-right 是翻转的左上格。 */
    private static final String REQUIRED = """
            "idle": { "loop": true, "ms": 100, "frames": [
              { "row": 0, "col": 0, "blink": { "row": 0, "col": 1 } },
              { "row": 1, "col": 0, "ms": 300, "blink": { "row": 1, "col": 1 } } ] },
            "tap-ready": { "loop": true, "frames": [ { "row": 0, "col": 0 } ] },
            "tap-left": { "loop": true, "frames": [ { "row": 0, "col": 1 } ] },
            "tap-right": { "loop": true, "frames": [ { "row": 0, "col": 0, "mirror": true } ] }""";

    private final Map<String, byte[]> files = new HashMap<>();
    private final PackLoader loader = new PackLoader(path -> {
        byte[] content = files.get(path);
        return content == null ? null : new ByteArrayInputStream(content);
    });

    @Test
    void assemblesAnimationsFromManifestAndSheet() throws IOException {
        givenPack(manifest(REQUIRED), sheet(2, 2));

        SpriteSheetPack pack = loader.load("test");

        assertEquals("测试角色", pack.displayName());
        assertEquals(4, pack.cellSize().getWidth());
        assertEquals(5, pack.cellSize().getHeight());
        assertEquals(5, pack.baseline());
        assertTrue(pack.actions().containsAll(PackManifest.REQUIRED_ACTIONS));
        Animation idle = pack.animation(CharacterPack.IDLE).orElseThrow();
        assertTrue(idle.loop());
        assertTrue(idle.hasBlinkFrames());
        assertEquals(Duration.ofMillis(100), idle.frames().get(0).duration());
        assertEquals(Duration.ofMillis(300), idle.frames().get(1).duration());
        assertEquals(new Rectangle2D(0, 5, 4, 5), idle.frames().get(1).viewport());
        assertEquals(new Rectangle2D(4, 5, 4, 5), idle.blinkFrames().get(1).viewport());
    }

    @Test
    void mirroredCellIsAFlippedCopyOfThatCell() throws IOException {
        givenPack(manifest(REQUIRED), sheet(2, 2));

        SpriteSheetPack pack = loader.load("test");

        Frame plain = pack.animation(CharacterPack.TAP_READY).orElseThrow().frames().getFirst();
        Frame flipped = pack.animation(CharacterPack.TAP_RIGHT).orElseThrow().frames().getFirst();
        assertNotSame(plain.sheet(), flipped.sheet());
        assertEquals(new Rectangle2D(0, 0, 4, 5), flipped.viewport());
        assertEquals(RED, plain.sheet().getPixelReader().getArgb(0, 2));
        assertEquals(RED, flipped.sheet().getPixelReader().getArgb(3, 2));
        assertEquals(0, flipped.sheet().getPixelReader().getArgb(0, 2));
    }

    @Test
    void sameMirroredCellIsCopiedOnlyOnce() throws IOException {
        givenPack(manifest(REQUIRED + """
                , "wave-back": { "frames": [ { "row": 0, "col": 0, "mirror": true } ] }"""), sheet(2, 2));

        SpriteSheetPack pack = loader.load("test");

        assertSame(pack.animation(CharacterPack.TAP_RIGHT).orElseThrow().frames().getFirst().sheet(),
                pack.animation("wave-back").orElseThrow().frames().getFirst().sheet());
    }

    @Test
    void unknownOrNullActionIsEmptyAndActionSetIsReadOnly() throws IOException {
        givenPack(manifest(REQUIRED), sheet(2, 2));

        SpriteSheetPack pack = loader.load("test");

        assertTrue(pack.animation("dance").isEmpty());
        assertTrue(pack.animation(null).isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> pack.actions().add("dance"));
    }

    @Test
    void missingPackIsReported() {
        assertFailure("找不到角色包 test");
    }

    @Test
    void brokenManifestIsReported() throws IOException {
        givenPack("{ \"name\": ", sheet(2, 2));
        assertFailure("动作表无效");
    }

    @Test
    void missingRequiredActionIsNamed() throws IOException {
        givenPack(manifest(REQUIRED.replace("\"tap-left\"", "\"tap-up\"")), sheet(2, 2));
        assertFailure("缺少必需的动作：tap-left");
    }

    @Test
    void cellOutsideSheetIsLocated() throws IOException {
        givenPack(manifest(REQUIRED + """
                , "far": { "frames": [ { "row": 2, "col": 0 } ] }"""), sheet(2, 2));
        assertFailure("动作 far 引用的格子（row 2，col 0）超出了精灵图");
    }

    @Test
    void blinkFramesMustCoverEveryFrameOrNone() throws IOException {
        givenPack(manifest(REQUIRED.replace(", \"ms\": 300, \"blink\": { \"row\": 1, \"col\": 1 }", "")), sheet(2, 2));
        assertFailure("actions.idle：闭眼帧要么每帧都写，要么都不写");
    }

    @Test
    void unknownFieldIsReportedWithItsPath() throws IOException {
        givenPack(manifest(REQUIRED.replace("\"mirror\": true", "\"mirorr\": true")), sheet(2, 2));
        assertFailure("未知字段 mirorr");
    }

    @Test
    void nonPositiveDurationIsRejected() throws IOException {
        givenPack(manifest(REQUIRED.replace("\"ms\": 300", "\"ms\": 0")), sheet(2, 2));
        assertFailure("ms 必须为正");
    }

    @Test
    void missingSheetIsReported() {
        files.put("test/pack.json", manifest(REQUIRED).getBytes(StandardCharsets.UTF_8));
        assertFailure("缺少精灵图 sheet.png");
    }

    @Test
    void undecodableSheetIsReported() {
        givenPack(manifest(REQUIRED), "not a png".getBytes(StandardCharsets.UTF_8));
        assertFailure("无法解码");
    }

    @Test
    void sheetMustBeAFileNextToTheManifest() {
        givenPack(manifest(REQUIRED).replace("\"sheet.png\"", "\"../other/sheet.png\""), new byte[0]);
        assertFailure("sheet 必须是与 pack.json 同目录的文件名");
    }

    @Test
    void bundledShiXiaoXinPackMatchesItsSpriteSheet() throws IOException {
        assertBundledPack(CharacterConfig.DEFAULT_PACK, "士小信");
    }

    @Test
    void bundledRuanXiaoMiaoPackMatchesItsSpriteSheet() throws IOException {
        SpriteSheetPack pack = assertBundledPack("ruan-xiao-miao", "软小喵");

        assertEquals(PackLoader.bundled().load(CharacterConfig.DEFAULT_PACK).actions(), pack.actions());
        List<Double> openEyes = columns(pack.animation(CharacterPack.IDLE).orElseThrow().frames());
        List<Double> closedEyes = columns(pack.animation(CharacterPack.IDLE).orElseThrow().blinkFrames());
        assertEquals(List.of(0.0, 2.0, 4.0, 5.0, 4.0, 2.0), openEyes);
        assertEquals(List.of(1.0, 3.0, 6.0, 7.0, 6.0, 3.0), closedEyes, "每个呼吸姿势有自己的闭眼格，眨眼时身体不跳动");
    }

    /** 内置角色包共用同一套格位，逐项核对动作表与真实精灵图。 */
    private static SpriteSheetPack assertBundledPack(String name, String displayName) throws IOException {
        SpriteSheetPack pack = PackLoader.bundled().load(name);

        assertEquals(displayName, pack.displayName());
        assertEquals(192, pack.cellSize().getWidth());
        assertEquals(208, pack.cellSize().getHeight());
        assertEquals(203, pack.baseline());
        assertTrue(pack.actions().containsAll(PackManifest.REQUIRED_ACTIONS));
        assertTrue(pack.animation(CharacterPack.IDLE).orElseThrow().hasBlinkFrames());
        List<String> taps = List.of(CharacterPack.TAP_READY, CharacterPack.TAP_LEFT, CharacterPack.TAP_RIGHT);
        for (int col = 0; col < taps.size(); col++) {
            Animation tap = pack.animation(taps.get(col)).orElseThrow();
            assertEquals(new Rectangle2D(col * 192, 11 * 208, 192, 208), tap.frames().getFirst().viewport(), taps.get(col));
            assertEquals(new Rectangle2D(col * 192, 12 * 208, 192, 208), tap.blinkFrames().getFirst().viewport(), taps.get(col));
        }
        Animation mouth = pack.animation("mouth-open").orElseThrow();
        Animation swallow = pack.animation("swallow").orElseThrow();
        assertEquals(4, mouth.frames().size());
        assertEquals(6, swallow.frames().size());
        assertEquals(new Rectangle2D(3 * 192, 13 * 208, 192, 208), mouth.frames().getLast().viewport());
        assertEquals(new Rectangle2D(0, 14 * 208, 192, 208), swallow.frames().getFirst().viewport());
        assertEquals(500, swallow.frames().stream().map(Frame::duration).mapToLong(Duration::toMillis).sum());
        return pack;
    }

    private static List<Double> columns(List<Frame> frames) {
        return frames.stream().map(frame -> frame.viewport().getMinX() / 192).toList();
    }

    private void givenPack(String manifest, byte[] sheet) {
        files.put("test/pack.json", manifest.getBytes(StandardCharsets.UTF_8));
        files.put("test/sheet.png", sheet);
    }

    private void assertFailure(String expected) {
        IOException failure = assertThrows(IOException.class, () -> loader.load("test"));
        assertTrue(failure.getMessage().contains(expected), failure.getMessage());
    }

    private static String manifest(String actions) {
        return """
                { "name": "测试角色", "sheet": "sheet.png", "cellWidth": 4, "cellHeight": 5, "baseline": 5,
                  "actions": { %s } }""".formatted(actions);
    }

    /** 每格 4 × 5 像素的透明精灵图，只把左上格最左一列涂红，便于检查翻转。 */
    private static byte[] sheet(int columns, int rows) {
        BufferedImage image = new BufferedImage(columns * 4, rows * 5, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 5; y++) {
            image.setRGB(0, y, RED);
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", png);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return png.toByteArray();
    }
}
