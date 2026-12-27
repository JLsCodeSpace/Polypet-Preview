package cn.edu.buaa.soft.polypet.api.service.loader;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EntryInfoTest {

    private static EntryInfo entry(EntryStatus status, List<String> missing, String reason) {
        return new EntryInfo("counter", "tap-counter", "tap-counter", "", false, status, missing, reason);
    }

    @Test
    void acceptsConsistentSnapshots() {
        assertDoesNotThrow(() -> entry(EntryStatus.ACTIVE, List.of(), ""));
        assertDoesNotThrow(() -> entry(EntryStatus.PENDING, List.of("input"), ""));
        assertDoesNotThrow(() -> entry(EntryStatus.FAILED, List.of(), "角色包文件损坏"));
        assertDoesNotThrow(() -> entry(EntryStatus.DISABLED, List.of(), ""));
        assertDoesNotThrow(() -> entry(EntryStatus.DISABLED, List.of("input"), ""));
    }

    @Test
    void rejectsInfoThatContradictsStatus() {
        assertThrows(IllegalArgumentException.class, () -> entry(EntryStatus.ACTIVE, List.of("input"), ""));
        assertThrows(IllegalArgumentException.class, () -> entry(EntryStatus.PENDING, List.of(), ""));
        assertThrows(IllegalArgumentException.class, () -> entry(EntryStatus.PENDING, List.of("input", " "), ""));
        assertThrows(IllegalArgumentException.class, () -> entry(EntryStatus.FAILED, List.of("input"), "启动失败"));
        assertThrows(IllegalArgumentException.class, () -> entry(EntryStatus.FAILED, List.of(), " "));
        assertThrows(IllegalArgumentException.class, () -> entry(EntryStatus.DISABLED, List.of(), "旧的原因"));
    }

    @Test
    void missingServicesIsAnImmutableCopy() {
        List<String> source = new ArrayList<>(List.of("input"));
        EntryInfo info = entry(EntryStatus.PENDING, source, "");
        source.add("pet");
        assertEquals(List.of("input"), info.missingServices());
        assertThrows(UnsupportedOperationException.class, () -> info.missingServices().add("tray"));
    }

    @Test
    void providedServicesDefaultToNoneAndAreCopied() {
        assertEquals(List.of(), entry(EntryStatus.ACTIVE, List.of(), "").provides());
        List<String> source = new ArrayList<>(List.of("counter"));
        EntryInfo info = new EntryInfo("counter", "tap-counter", "tap-counter", "", false, source,
                EntryStatus.ACTIVE, List.of(), "");
        source.add("pet");
        assertEquals(List.of("counter"), info.provides());
        assertThrows(NullPointerException.class, () -> new EntryInfo("counter", "tap-counter", "tap-counter", "", false,
                null, EntryStatus.ACTIVE, List.of(), ""));
    }

    @Test
    void rejectsNulls() {
        assertThrows(NullPointerException.class, () -> entry(null, List.of(), ""));
        assertThrows(NullPointerException.class, () -> entry(EntryStatus.ACTIVE, null, ""));
        assertThrows(NullPointerException.class, () -> entry(EntryStatus.ACTIVE, List.of(), null));
    }
}
