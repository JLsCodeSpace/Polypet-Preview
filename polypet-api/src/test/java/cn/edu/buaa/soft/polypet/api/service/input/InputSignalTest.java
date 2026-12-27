package cn.edu.buaa.soft.polypet.api.service.input;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class InputSignalTest {

    @Test
    void acceptsZeroHeldForFinalRelease() {
        assertDoesNotThrow(() -> new InputSignal(Device.KEYBOARD, Instant.now(), 0));
    }

    @Test
    void rejectsNegativeHeld() {
        assertThrows(IllegalArgumentException.class, () -> new InputSignal(Device.MOUSE, Instant.now(), -1));
    }

    @Test
    void rejectsNullDeviceOrTime() {
        assertThrows(NullPointerException.class, () -> new InputSignal(null, Instant.now(), 1));
        assertThrows(NullPointerException.class, () -> new InputSignal(Device.MOUSE, null, 1));
    }
}
