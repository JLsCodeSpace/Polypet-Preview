package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.pack;
import static cn.edu.buaa.soft.polypet.plugin.plugincenter.Fixtures.provider;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 走一遍用户的操作，默认是只能开一个的两个角色。启停请求先排队再执行，与内核异步处理的顺序一致。 */
class PackageSwitcherTest {

    @TempDir
    private Path directory;

    private final Map<String, EntryInfo> entries = new LinkedHashMap<>();
    private final List<Runnable> requests = new ArrayList<>();
    private PackageSwitcher switcher;

    @BeforeEach
    void penguinIsRunning() {
        put("penguin", EntryStatus.ACTIVE, "character", "character-penguin");
        put("cat", EntryStatus.DISABLED, "character", "character-cat");
        restart();
    }

    @Test
    void packageSwitchRestoresTheCharacterThatWasRunning() {
        switchPackage(false);
        assertEquals(List.of(), running());
        switchPackage(true);
        assertEquals(List.of("penguin"), running());

        switchEntry("cat", true);
        assertEquals(List.of("cat"), running());
        switchPackage(false);
        restart();
        switchPackage(true);
        assertEquals(List.of("cat"), running(), "重启后仍然恢复关闭前的角色");
    }

    @Test
    void switchingOffTheLastEntryIsRememberedToo() {
        switchEntry("cat", true);
        switchEntry("cat", false);
        assertEquals(List.of(), running());

        switchPackage(true);
        assertEquals(List.of("cat"), running());
    }

    @Test
    void componentsSwitchedOffOneByOneAllComeBack() {
        threeIndependentComponents();

        switchEntry("input", false);
        switchEntry("core", false);
        restart();
        switchEntry("view", false);
        switchPackage(true);
        assertEquals(List.of("core", "input", "view"), running());
    }

    @Test
    void aComponentLeftOffStaysOffWhenThePackageIsToggled() {
        threeIndependentComponents();

        switchEntry("input", false);
        switchPackage(false);
        switchPackage(true);
        assertEquals(List.of("core", "view"), running());
    }

    @Test
    void clicksWhileThePackageIsStillSwitchingAreIgnored() {
        threeIndependentComponents();

        switcher.switchPackage(summary(), false);
        requests.removeFirst().run();
        switchPackage(false);
        assertEquals(List.of(), running());

        switcher.switchPackage(summary(), true);
        requests.removeFirst().run();
        switchPackage(false);
        assertEquals(List.of("core", "input", "view"), running());

        switchPackage(false);
        assertEquals(List.of(), running(), "处理完后重新响应点击");
    }

    @Test
    void withoutMemoryOnlyTheFirstCharacterStarts() {
        put("penguin", EntryStatus.DISABLED, "character", "character-penguin");

        switchPackage(true);
        assertEquals(List.of("penguin"), running());
    }

    private void threeIndependentComponents() {
        entries.clear();
        put("core", EntryStatus.ACTIVE, "activity");
        put("input", EntryStatus.ACTIVE);
        put("view", EntryStatus.ACTIVE);
    }

    private void restart() {
        switcher = new PackageSwitcher(new PackageMemory(() -> directory, new FailingLogger()),
                (entry, enabled, finished) -> requests.add(() -> {
                    apply(entry.id(), enabled);
                    finished.run();
                }));
    }

    private void switchPackage(boolean enabled) {
        switcher.switchPackage(summary(), enabled);
        runRequests();
    }

    private void switchEntry(String id, boolean enabled) {
        switcher.switchEntry(summary(), entries.get(id), enabled);
        runRequests();
    }

    private void runRequests() {
        requests.forEach(Runnable::run);
        requests.clear();
    }

    /** 与内核相同：启用一个条目时，提供同一服务的其他条目自动停用。 */
    private void apply(String id, boolean enabled) {
        if (enabled) {
            for (String other : List.copyOf(entries.keySet())) {
                if (!other.equals(id) && !Collections.disjoint(entries.get(other).provides(), entries.get(id).provides())) {
                    change(other, EntryStatus.DISABLED);
                }
            }
        }
        change(id, enabled ? EntryStatus.ACTIVE : EntryStatus.DISABLED);
    }

    private void change(String id, EntryStatus status) {
        put(id, status, entries.get(id).provides().toArray(String[]::new));
    }

    private void put(String id, EntryStatus status, String... provides) {
        entries.put(id, provider(id, "character", status, provides));
    }

    private PackageSummary summary() {
        return Fixtures.summary(pack("character", PackageCategory.FEATURE), List.copyOf(entries.values()));
    }

    private List<String> running() {
        return entries.values().stream().filter(entry -> entry.status() == EntryStatus.ACTIVE).map(EntryInfo::id).toList();
    }

    private static final class FailingLogger implements Logger {
        @Override public void info(String message) { fail(message); }
        @Override public void warn(String message) { fail(message); }
        @Override public void warn(String message, Throwable error) { fail(message, error); }
        @Override public void error(String message, Throwable error) { fail(message, error); }
    }
}
