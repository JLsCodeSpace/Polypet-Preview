package cn.edu.buaa.soft.polypet.kernel;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceRegistryTest {
    private static final ServiceKey<Runnable> HELLO = ServiceKey.of("hello", Runnable.class);

    private final AtomicInteger changes = new AtomicInteger();
    private final ServiceRegistry registry = new ServiceRegistry(changes::incrementAndGet);
    private final Runnable hello = () -> {};

    @Test
    void looksUpServiceWithEquivalentKey() {
        registry.provide("provider", HELLO, hello);

        assertSame(hello, lookup(ServiceKey.of("hello", Runnable.class)).orElseThrow());
    }

    @Test
    void returnsEmptyForMissingServiceOrDifferentType() {
        assertTrue(lookup(HELLO).isEmpty());
        registry.provide("provider", HELLO, hello);

        assertTrue(lookup(ServiceKey.of("hello", Object.class)).isEmpty());
        assertTrue(lookup(ServiceKey.of("other", Runnable.class)).isEmpty());
    }

    @Test
    void rejectsSameNameEvenWithDifferentType() {
        registry.provide("provider", HELLO, hello);

        assertThrows(IllegalStateException.class, () -> registry.provide("provider", HELLO, hello));
        assertThrows(IllegalStateException.class,
                () -> registry.provide("other", ServiceKey.of("hello", String.class), "你好"));
        assertSame(hello, lookup(HELLO).orElseThrow());
        assertEquals(1, changes.get());
    }

    @Test
    void rejectsNullService() {
        assertThrows(IllegalArgumentException.class, () -> registry.provide("provider", HELLO, null));
        assertTrue(lookup(HELLO).isEmpty());
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void checksServiceTypeAtRuntime() {
        ServiceKey rawKey = HELLO;

        assertThrows(IllegalArgumentException.class, () -> registry.provide("provider", rawKey, new Object()));
        assertTrue(lookup(HELLO).isEmpty());
    }

    @Test
    void oldHandleCannotRemoveAReplacementRegistration() {
        Disposable original = registry.provide("provider", HELLO, hello);
        original.dispose();
        assertTrue(lookup(HELLO).isEmpty());

        Disposable replacement = registry.provide("provider", HELLO, hello);
        original.dispose();
        assertSame(hello, lookup(HELLO).orElseThrow());

        replacement.dispose();
        assertTrue(lookup(HELLO).isEmpty());
        assertEquals(4, changes.get());
    }

    private <T> Optional<T> lookup(ServiceKey<T> key) {
        return ServiceRegistry.lookup(registry.snapshot(), key);
    }
}
