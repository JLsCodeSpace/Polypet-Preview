package cn.edu.buaa.soft.polypet.plugin.character;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CharacterConfigTest {

    /** 与内核绑定条目配置时一样拒绝未知字段。 */
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Test
    void omittedPackMeansShiXiaoXin() {
        assertEquals(CharacterConfig.DEFAULT_PACK, new CharacterConfig(null).pack());
        assertEquals(CharacterConfig.DEFAULT_PACK, JSON.readValue("{}", CharacterConfig.class).pack());
    }

    @Test
    void bindsPackNameFromEntryConfig() {
        assertEquals("ruan-xiao-miao", JSON.readValue("{\"pack\":\"ruan-xiao-miao\"}", CharacterConfig.class).pack());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "../shi-xiao-xin", "packs/x", "Shi", "-x", "x-", "x--y", "士小信"})
    void rejectsNamesThatAreNotPlainPackNames(String pack) {
        assertThrows(IllegalArgumentException.class, () -> new CharacterConfig(pack));
    }
}
