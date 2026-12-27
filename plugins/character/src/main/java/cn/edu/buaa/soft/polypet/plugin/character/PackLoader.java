package cn.edu.buaa.soft.polypet.plugin.character;

import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import cn.edu.buaa.soft.polypet.api.service.character.Frame;
import javafx.geometry.Dimension2D;
import javafx.scene.image.Image;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 读取一个角色包：先解析并校验动作表，再解码精灵图、检查格子是否在图内，最后组装成 {@link SpriteSheetPack}。
 *
 * <p>文件从哪里读由 {@link Resources} 决定：运行时读插件 jar 里的 {@code packs/}，测试时可以换成内存中的数据。
 * 任何一步失败都抛出 {@link IOException}，消息说明是哪个角色包、哪里不对，可以直接作为故障原因展示。
 */
final class PackLoader {

    /** 按 {@code <角色包名>/<文件名>} 打开角色包里的文件。 */
    @FunctionalInterface
    interface Resources {

        /**
         * 打开一个文件，由调用方关闭。
         *
         * @return 文件内容；文件不存在时返回 {@code null}
         * @throws IOException 文件存在但无法读取
         */
        InputStream open(String path) throws IOException;
    }

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();

    private final Resources resources;

    PackLoader(Resources resources) {
        this.resources = Objects.requireNonNull(resources, "资源来源");
    }

    /** 读取插件 jar 内置的角色包，它们位于本包资源的 {@code packs/} 目录下。 */
    static PackLoader bundled() {
        return new PackLoader(path -> PackLoader.class.getResourceAsStream("packs/" + path));
    }

    /**
     * 加载一个角色包。
     *
     * @param pack 角色包名（已由 {@link CharacterConfig} 校验）
     * @throws IOException 角色包不存在、无法读取，或者动作表、精灵图不合格
     */
    SpriteSheetPack load(String pack) throws IOException {
        PackManifest manifest = readManifest(pack);
        Image sheet = readSheet(pack, manifest.sheet());
        try {
            manifest.checkFits(sheet.getWidth(), sheet.getHeight());
            return assemble(manifest, new SheetCells(sheet, manifest.cellWidth(), manifest.cellHeight()));
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            throw new IOException("角色包 " + pack + " 无效：" + invalid.getMessage(), invalid);
        }
    }

    private PackManifest readManifest(String pack) throws IOException {
        try (InputStream input = resources.open(pack + "/pack.json")) {
            if (input == null) {
                throw new IOException("找不到角色包 " + pack);
            }
            PackManifest manifest = JSON.readValue(input, PackManifest.class);
            if (manifest == null) {
                throw new IOException("角色包 " + pack + " 的动作表是空的");
            }
            return manifest;
        } catch (JacksonException invalid) {
            throw new IOException("角色包 " + pack + " 的动作表无效：" + explain(invalid), invalid);
        }
    }

    private Image readSheet(String pack, String file) throws IOException {
        try (InputStream input = resources.open(pack + "/" + file)) {
            if (input == null) {
                throw new IOException("角色包 " + pack + " 缺少精灵图 " + file);
            }
            Image image = new Image(input);
            if (image.isError() || image.getWidth() <= 0 || image.getHeight() <= 0) {
                throw new IOException("角色包 " + pack + " 的精灵图 " + file + " 无法解码", image.getException());
            }
            return image;
        }
    }

    private static SpriteSheetPack assemble(PackManifest manifest, SheetCells cells) {
        Map<String, Animation> animations = new HashMap<>();
        for (Map.Entry<String, PackManifest.ActionSpec> action : manifest.actions().entrySet()) {
            List<Frame> frames = new ArrayList<>();
            List<Frame> blinkFrames = new ArrayList<>();
            for (PackManifest.FrameSpec spec : action.getValue().frames()) {
                Duration duration = Duration.ofMillis(spec.ms());
                frames.add(cells.frame(spec.cell(), duration));
                if (spec.blink() != null) {
                    blinkFrames.add(cells.frame(spec.blink(), duration));
                }
            }
            animations.put(action.getKey(), new Animation(frames, blinkFrames, action.getValue().loop()));
        }
        return new SpriteSheetPack(manifest.name(),
                new Dimension2D(manifest.cellWidth(), manifest.cellHeight()), manifest.baseline(), animations);
    }

    /** 优先使用 record 自己给出的校验说明，并带上出错字段在动作表里的位置。 */
    private static String explain(JacksonException invalid) {
        String reason;
        if (invalid instanceof UnrecognizedPropertyException unknown) {
            reason = "未知字段 " + unknown.getPropertyName();
        } else if (invalid.getCause() instanceof IllegalArgumentException rule && rule.getMessage() != null) {
            reason = rule.getMessage();
        } else {
            reason = invalid.getOriginalMessage();
        }
        String path = path(invalid.getPath());
        return path.isEmpty() ? reason : path + "：" + reason;
    }

    private static String path(List<JacksonException.Reference> references) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference reference : references) {
            if (reference.getPropertyName() != null) {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(reference.getPropertyName());
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.toString();
    }
}
