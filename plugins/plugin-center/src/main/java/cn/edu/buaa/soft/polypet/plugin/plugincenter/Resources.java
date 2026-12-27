package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.Logger;
import javafx.scene.image.Image;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

/**
 * 读取控制中心 jar 内的样式表、图片和图标路径。
 *
 * <p>一律经输入流读取，不把 jar 内资源的地址交给 JavaFX：否则 JavaFX 会一直占着影子 jar，退出时删不掉、热重载时换不掉。
 * 资源缺失或损坏时记一条警告并返回空，界面退回默认样式或不显示该图片，不影响其他功能。
 */
final class Resources {

    private final Logger log;

    Resources(Logger log) {
        this.log = log;
    }

    /** 样式表转成 {@code data:} URI。 */
    Optional<String> stylesheet(String name) {
        return bytes(name).map(css -> "data:text/css;base64," + Base64.getEncoder().encodeToString(css));
    }

    Optional<Image> image(String name) {
        return bytes(name).map(data -> new Image(new ByteArrayInputStream(data)))
                .filter(image -> {
                    if (image.isError()) {
                        log.warn("图片无法解码：" + name);
                    }
                    return !image.isError();
                });
    }

    /** 文本资源，去掉首尾空白。 */
    Optional<String> text(String name) {
        return bytes(name).map(data -> new String(data, StandardCharsets.UTF_8).strip());
    }

    private Optional<byte[]> bytes(String name) {
        try (InputStream input = Resources.class.getResourceAsStream(name)) {
            if (input == null) {
                log.warn("控制中心缺少资源 " + name);
                return Optional.empty();
            }
            return Optional.of(input.readAllBytes());
        } catch (IOException failure) {
            log.warn("控制中心资源 " + name + " 无法读取", failure);
            return Optional.empty();
        }
    }
}
