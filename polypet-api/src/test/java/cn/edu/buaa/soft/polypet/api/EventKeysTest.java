package cn.edu.buaa.soft.polypet.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 三种事件键共用 "能力/动作" 命名规则。 */
class EventKeysTest {

    @Test
    void acceptsCapabilitySlashAction() {
        assertEquals("input/tap", EventKey.of("input/tap", String.class).name());
        assertEquals("pet/click", BailKey.of("pet/click", String.class, Boolean.class).name());
        assertEquals("input/filter", WaterfallKey.of("input/filter", String.class, Boolean.class).name());
        assertEquals("plugin-center/opened", EventKey.of("plugin-center/opened", String.class).name());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "tap", "input/", "/tap", "input/tap/now", "Input/tap", "input/Tap", "input tap"})
    void allKindsRejectMalformedNames(String name) {
        assertThrows(IllegalArgumentException.class, () -> EventKey.of(name, String.class));
        assertThrows(IllegalArgumentException.class, () -> BailKey.of(name, String.class, Boolean.class));
        assertThrows(IllegalArgumentException.class, () -> WaterfallKey.of(name, String.class, Boolean.class));
    }

    @Test
    void allKindsRejectNullTypes() {
        assertThrows(NullPointerException.class, () -> EventKey.of("a/b", null));
        assertThrows(NullPointerException.class, () -> BailKey.of("a/b", String.class, null));
        assertThrows(NullPointerException.class, () -> WaterfallKey.of("a/b", null, Boolean.class));
    }

    @Test
    void equalityIncludesTypes() {
        assertEquals(EventKey.of("a/b", String.class), EventKey.of("a/b", String.class));
        assertNotEquals(EventKey.of("a/b", String.class), EventKey.of("a/b", Integer.class));
        assertNotEquals(BailKey.of("a/b", String.class, Boolean.class), BailKey.of("a/b", String.class, String.class));
    }
}
