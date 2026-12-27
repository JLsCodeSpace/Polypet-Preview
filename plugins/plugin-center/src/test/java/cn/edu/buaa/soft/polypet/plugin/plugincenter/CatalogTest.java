package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.entry;
import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.pack;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogTest {

    @Test
    void groupsEntriesByPackageAndSplitsPagesByCategory() {
        var catalog = new Catalog(
                List.of(pack("character", PackageCategory.FEATURE), pack("pet-window", PackageCategory.SYSTEM),
                        pack("tray", PackageCategory.SYSTEM)),
                List.of(entry("tray", "tray", EntryStatus.ACTIVE),
                        entry("xiaoxin-window", "pet-window", EntryStatus.ACTIVE),
                        entry("xiaoxin-character", "character", EntryStatus.ACTIVE),
                        entry("xiaoxin-tray", "pet-window", EntryStatus.DISABLED)));

        assertEquals(List.of("character"), ids(catalog.in(PackageCategory.FEATURE)));
        assertEquals(List.of("pet-window", "tray"), ids(catalog.in(PackageCategory.SYSTEM)));
        var petWindow = catalog.find("pet-window").orElseThrow();
        assertEquals(List.of("xiaoxin-window", "xiaoxin-tray"),
                petWindow.entries().stream().map(e -> e.id()).toList());
    }

    @Test
    void handlesNothingInstalled() {
        var catalog = new Catalog(List.of(), List.of());

        assertTrue(catalog.in(PackageCategory.FEATURE).isEmpty());
        assertTrue(catalog.in(PackageCategory.SYSTEM).isEmpty());
        assertFalse(catalog.find("tray").isPresent());
    }

    @Test
    void keepsInstalledPackagesWithoutEntries() {
        var catalog = new Catalog(List.of(pack("input-demo", PackageCategory.SYSTEM)), List.of());

        var demo = catalog.find("input-demo").orElseThrow();
        assertTrue(demo.entries().isEmpty());
        assertEquals(List.of(PackageTag.UNCONFIGURED), demo.tags());
    }

    @Test
    void collectsEntriesWithoutPackageIntoOneSettingsCard() {
        var catalog = new Catalog(List.of(pack("tray", PackageCategory.SYSTEM)),
                List.of(entry("lost", "", EntryStatus.FAILED), entry("gone", "", EntryStatus.DISABLED)));

        var missing = catalog.find("").orElseThrow();
        assertEquals(List.of("tray", ""), ids(catalog.in(PackageCategory.SYSTEM)));
        assertEquals(2, missing.entries().size());
        assertEquals(List.of(PackageTag.UNAVAILABLE), missing.tags());
        assertTrue(missing.switchable());
    }

    private static List<String> ids(List<PackageSummary> summaries) {
        return summaries.stream().map(PackageSummary::id).toList();
    }
}
