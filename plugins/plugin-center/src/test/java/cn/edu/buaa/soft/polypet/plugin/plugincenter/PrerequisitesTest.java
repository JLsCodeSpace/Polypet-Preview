package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.lacking;
import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.pack;
import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.provider;
import static org.junit.jupiter.api.Assertions.assertEquals;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PrerequisitesTest {

    private static final List<PackageInfo> PACKAGES = List.of(
            new PackageInfo("character", "角色包", "0.1.0", PackageCategory.FEATURE),
            pack("neon", PackageCategory.FEATURE), pack("watcher", PackageCategory.FEATURE));
    private static final EntryInfo NEON = lacking("neon", "neon", EntryStatus.DISABLED, "character-a");
    private static final EntryInfo OTHER = provider("cat", "character", EntryStatus.ACTIVE, "character", "character-b");

    @Test
    void namesTheEntryToSwitchOnFirst() {
        var penguin = new EntryInfo("penguin", "character", "character", "角色：士小信。默认形象。", false,
                List.of("character", "character-a"), EntryStatus.DISABLED, List.of(), "");
        var prerequisites = new Prerequisites(PACKAGES, List.of(penguin, OTHER, NEON));

        assertEquals(Optional.of("需要先开启「角色包」里的 penguin（角色：士小信）"), prerequisites.unmet(NEON));
        assertEquals(prerequisites.unmet(NEON), prerequisites.unmet(List.of(NEON)));
        assertEquals(Optional.empty(), prerequisites.unmet(penguin));
    }

    @ParameterizedTest
    @EnumSource(value = EntryStatus.class, names = "DISABLED", mode = EnumSource.Mode.EXCLUDE)
    void aProviderThatIsOnDoesNotBlockEvenBeforeItIsReady(EntryStatus status) {
        var penguin = new EntryInfo("penguin", "character", "character", "", false, List.of("character-a"), status,
                status == EntryStatus.PENDING ? List.of("app") : List.of(), status == EntryStatus.FAILED ? "损坏" : "");

        assertEquals(Optional.empty(), new Prerequisites(PACKAGES, List.of(penguin, NEON)).unmet(NEON));
    }

    @Test
    void entriesThatAreOnCanAlwaysBeSwitchedOff() {
        var waiting = lacking("neon", "neon", EntryStatus.PENDING, "character-a");

        assertEquals(Optional.empty(), new Prerequisites(PACKAGES, List.of(waiting)).unmet(waiting));
    }

    @Test
    void explainsMissingAndAlternativeProviders() {
        var recorder = lacking("recorder", "report", EntryStatus.DISABLED, "input");

        assertEquals(Optional.of("没有可用的插件提供 input"),
                new Prerequisites(PACKAGES, List.of(recorder)).unmet(recorder));
        var windows = provider("windows", "input-windows", EntryStatus.DISABLED, "input");
        var demo = provider("demo", "input-demo", EntryStatus.DISABLED, "input");
        assertEquals(Optional.of("需要先开启「input-windows」里的 windows 或「input-demo」里的 demo"),
                new Prerequisites(PACKAGES, List.of(recorder, windows, demo)).unmet(recorder));
    }

    @Test
    void aPackageSwitchTurnsItsOwnProvidersOnToo() {
        var feed = provider("feed", "watcher", EntryStatus.DISABLED, "watcher-feed");
        var card = lacking("card", "watcher", EntryStatus.DISABLED, "watcher-feed");
        var outside = lacking("outside", "watcher", EntryStatus.DISABLED, "character-a");
        var prerequisites = new Prerequisites(PACKAGES, List.of(feed, card, outside));

        assertEquals(Optional.of("需要先开启「watcher-名称」里的 feed"), prerequisites.unmet(card));
        assertEquals(Optional.empty(), prerequisites.unmet(List.of(feed, card)));
        assertEquals(Optional.empty(), prerequisites.unmet(List.of(outside, feed)), "只要有一个能用就不锁住整个包");
        assertEquals(Optional.empty(), prerequisites.unmet(List.of()));
    }
}
