package cn.edu.buaa.soft.polypet.plugin.petwindow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PetWindowConfigTest {

    /** 与内核绑定条目配置时一样拒绝未知字段。 */
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Test
    void omittedScaleMeansOriginalSize() {
        assertEquals(PetWindowConfig.DEFAULT_SCALE, new PetWindowConfig(null).scale());
        assertEquals(PetWindowConfig.DEFAULT_SCALE, JSON.readValue("{}", PetWindowConfig.class).scale());
    }

    @Test
    void bindsTheDefaultConfigEntry() {
        assertEquals(1.0, JSON.readValue("{\"scale\":1.0}", PetWindowConfig.class).scale());
        assertEquals(2.0, JSON.readValue("{\"scale\":2}", PetWindowConfig.class).scale());
    }

    @ParameterizedTest
    @ValueSource(doubles = {PetWindowConfig.MIN_SCALE, 1.25, PetWindowConfig.MAX_SCALE})
    void acceptsScalesWithinRange(double scale) {
        assertEquals(scale, new PetWindowConfig(scale).scale());
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.49, 2.01, 0, -1, Double.NaN, Double.POSITIVE_INFINITY})
    void rejectsScalesOutsideRange(double scale) {
        assertThrows(IllegalArgumentException.class, () -> new PetWindowConfig(scale));
    }
}
