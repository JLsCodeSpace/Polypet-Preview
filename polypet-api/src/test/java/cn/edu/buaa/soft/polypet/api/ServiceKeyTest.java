package cn.edu.buaa.soft.polypet.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ServiceKeyTest {

    @Test
    void keysWithSameNameAndTypeAreEqual() {
        ServiceKey<Runnable> a = ServiceKey.of("plugin-center", Runnable.class);
        ServiceKey<Runnable> b = new ServiceKey<>("plugin-center", Runnable.class);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    void keysDifferInNameOrTypeAreNotEqual() {
        ServiceKey<Runnable> base = ServiceKey.of("input", Runnable.class);
        assertNotEquals(base, ServiceKey.of("input2", Runnable.class));
        assertNotEquals(base, ServiceKey.of("input", Object.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "Input", "1input", "-input", "input/tap", "in put", "输入"})
    void rejectsMalformedNames(String name) {
        assertThrows(IllegalArgumentException.class, () -> ServiceKey.of(name, Runnable.class));
    }

    @Test
    void rejectsNullArguments() {
        assertThrows(NullPointerException.class, () -> ServiceKey.of(null, Runnable.class));
        assertThrows(NullPointerException.class, () -> ServiceKey.of("input", null));
    }
}
