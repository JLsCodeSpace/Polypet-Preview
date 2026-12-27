package cn.edu.buaa.soft.polypet.api.service.loader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PackageInfoTest {

    @Test
    void keepsCategory() {
        assertEquals(PackageCategory.SYSTEM, new PackageInfo("tray", "托盘", "0.1.0", PackageCategory.SYSTEM).category());
    }

    @Test
    void rejectsMissingFields() {
        assertThrows(NullPointerException.class, () -> new PackageInfo("tray", "托盘", "0.1.0", null));
        assertThrows(NullPointerException.class, () -> new PackageInfo(null, "托盘", "0.1.0", PackageCategory.SYSTEM));
    }
}
