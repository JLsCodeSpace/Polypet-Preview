package cn.edu.buaa.soft.polypet.kernel.config;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PluginConfigReaderTest {

    @Test
    void describesNestedTypeMismatchWithoutIncludingTheValue() {
        var config = ConfigJson.MAPPER.readTree("""
                {"windows":[{"width":"secret-config-value"}]}
                """);

        var error = assertThrows(IllegalArgumentException.class, () -> PluginConfigReader.resolve(new Sample(), config));

        assertEquals("插件配置无效：字段 windows[0].width 应为 int", error.getMessage());
        assertFalse(error.toString().contains("secret-config-value"));
        assertNull(error.getCause());
    }

    @Test
    void identifiesAnUnknownFieldWithoutIncludingTheValue() {
        var config = ConfigJson.MAPPER.readTree("""
                {"unused":"secret-config-value"}
                """);

        var error = assertThrows(IllegalArgumentException.class, () -> PluginConfigReader.resolve(new Sample(), config));

        assertEquals("插件配置无效：字段 unused 未定义", error.getMessage());
        assertFalse(error.toString().contains("secret-config-value"));
        assertNull(error.getCause());
    }

    record WindowSettings(int width) {
    }

    record Settings(List<WindowSettings> windows) {
    }

    static final class Sample implements Plugin<Settings> {

        @Override
        public void apply(Context ctx, Settings config) {
        }
    }
}
