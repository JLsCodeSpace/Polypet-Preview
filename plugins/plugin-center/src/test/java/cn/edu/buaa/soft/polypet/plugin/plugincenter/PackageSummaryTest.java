package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.entry;
import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.pack;
import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.provider;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PackageSummaryTest {

    private static PackageSummary summary(EntryInfo... entries) {
        return Fixtures.summary(pack("character", PackageCategory.FEATURE), List.of(entries));
    }

    @Test
    void essentialEntryLocksThePackageSwitch() {
        var summary = summary(entry("window", "character", EntryStatus.ACTIVE, true),
                entry("tray", "character", EntryStatus.DISABLED));

        assertFalse(summary.switchable());
        assertTrue(summary.switchedOn());
        assertEquals(List.of(PackageTag.ESSENTIAL), summary.tags());
    }

    @Test
    void switchIsOnWhileAnyEntryIsEnabled() {
        assertTrue(summary(entry("a", "character", EntryStatus.DISABLED),
                entry("b", "character", EntryStatus.PENDING)).switchedOn());
        assertTrue(summary(entry("a", "character", EntryStatus.FAILED)).switchedOn());
        assertFalse(summary(entry("a", "character", EntryStatus.DISABLED),
                entry("b", "character", EntryStatus.DISABLED)).switchedOn());
    }

    @Test
    void packageWithoutEntriesHasNoSwitch() {
        var summary = summary();

        assertFalse(summary.switchable());
        assertFalse(summary.switchedOn());
        assertEquals("共 0 个", summary.componentCounts());
        assertFalse(summary.description().isBlank());
    }

    @Test
    void tagsAndCountsReflectEveryState() {
        var summary = summary(entry("a", "character", EntryStatus.ACTIVE),
                entry("b", "character", EntryStatus.PENDING),
                entry("c", "character", EntryStatus.FAILED),
                entry("d", "character", EntryStatus.DISABLED));

        assertEquals(List.of(PackageTag.FAILED, PackageTag.WAITING), summary.tags());
        assertEquals("共 4 个 · 1 运行中 · 1 等待 · 1 已停用 · 1 异常", summary.componentCounts());
        assertEquals(List.of("c：角色包文件损坏"), summary.failures());
        assertTrue(summary.switchable());
    }

    @Test
    void usesFirstNonBlankEntryDescription() {
        var described = new EntryInfo("b", "b-plugin", "character", "读取角色的精灵图", false,
                EntryStatus.ACTIVE, List.of(), "");
        var summary = summary(entry("a", "character", EntryStatus.ACTIVE), described);

        assertEquals("读取角色的精灵图", summary.description());
    }

    @Test
    void packageDescriptionWinsOverEntryDescription() {
        var info = new PackageInfo("character", "角色包", "0.1.0", PackageCategory.FEATURE, "内置多个角色");
        var described = new EntryInfo("b", "b-plugin", "character", "角色：士小信", false,
                EntryStatus.ACTIVE, List.of(), "");

        assertEquals("内置多个角色", Fixtures.summary(info, List.of(described)).description());
        assertEquals("内置多个角色", Fixtures.summary(info, List.of()).description());
    }

    @Test
    void copiesEntriesAndRejectsMissingPackage() {
        List<EntryInfo> entries = new ArrayList<>(List.of(entry("a", "character", EntryStatus.ACTIVE)));
        var summary = Fixtures.summary(pack("character", PackageCategory.FEATURE), entries);
        entries.clear();

        assertEquals(1, summary.entries().size());
        assertThrows(UnsupportedOperationException.class, () -> summary.entries().clear());
        assertThrows(NullPointerException.class,
                () -> PackageSummary.of(null, List.of(), new Prerequisites(List.of(), List.of())));
    }

    @Test
    void resumesRememberedEntriesAndIgnoresThoseNoLongerConfigured() {
        var summary = summary(provider("first", "character", EntryStatus.DISABLED, "character"),
                provider("second", "character", EntryStatus.DISABLED, "character"),
                entry("extra", "character", EntryStatus.DISABLED));

        assertEquals(List.of("second"), ids(summary.toResume(List.of("second"))));
        assertEquals(List.of("extra", "second"), ids(summary.toResume(List.of("removed", "extra", "second"))));
    }

    @Test
    void withoutUsableMemoryStartsEverythingExceptCompetingEntries() {
        var summary = summary(provider("first", "character", EntryStatus.DISABLED, "character", "character-a"),
                provider("second", "character", EntryStatus.DISABLED, "character", "character-b"),
                entry("extra", "character", EntryStatus.DISABLED));

        assertEquals(List.of("first", "extra"), ids(summary.toResume(List.of())));
        assertEquals(List.of("first", "extra"), ids(summary.toResume(List.of("removed"))));
        assertEquals(List.of("second"), ids(summary.toResume(List.of("second", "first"))), "记录里有冲突时保留靠前的");
    }

    @Test
    void remembersWorkingEntriesBeforeFailedOnes() {
        assertEquals(List.of("working", "waiting", "failed"), summary(
                entry("failed", "character", EntryStatus.FAILED), entry("working", "character", EntryStatus.ACTIVE),
                entry("off", "character", EntryStatus.DISABLED), entry("waiting", "character", EntryStatus.PENDING))
                .switchedOnIds());
    }

    private static List<String> ids(List<EntryInfo> entries) {
        return entries.stream().map(EntryInfo::id).toList();
    }
}
