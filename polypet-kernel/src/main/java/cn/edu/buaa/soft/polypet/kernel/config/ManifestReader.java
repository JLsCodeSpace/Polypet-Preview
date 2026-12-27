package cn.edu.buaa.soft.polypet.kernel.config;

import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.ObjectReader;

import java.io.IOException;
import java.io.InputStream;

/**
 * 把 plugin.json 解析成内核使用的插件清单。
 *
 * <p>单一职责与面向抽象：只依赖输入流，文件和 JAR 条目可以共用这一入口。
 */
public final class ManifestReader {

    private static final ObjectReader READER = ConfigJson.MAPPER.readerFor(PluginManifest.class)
            .without(StreamReadFeature.AUTO_CLOSE_SOURCE);

    private ManifestReader() {
    }

    /**
     * 读取一份清单。输入流的所有权由调用方保留。
     *
     * @throws IOException 清单缺失、不可读取、格式错误或 API 版本不兼容
     */
    public static PluginManifest read(InputStream input) throws IOException {
        if (input == null) {
            throw new IOException("缺少 plugin.json");
        }
        try {
            PluginManifest manifest = READER.readValue(input);
            if (manifest == null) {
                throw new IOException("plugin.json 必须包含一个插件包对象");
            }
            return manifest;
        } catch (JacksonException invalid) {
            throw new IOException("无效的 plugin.json：" + invalid.getOriginalMessage(), invalid);
        }
    }
}
