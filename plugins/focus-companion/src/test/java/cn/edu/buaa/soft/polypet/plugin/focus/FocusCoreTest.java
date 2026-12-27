package cn.edu.buaa.soft.polypet.plugin.focus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import cn.edu.buaa.soft.polypet.api.service.study.*;
import static org.junit.jupiter.api.Assertions.*;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.*;
import cn.edu.buaa.soft.polypet.api.service.study.FocusControlService.Command;
import tools.jackson.databind.json.JsonMapper;

class FocusCoreTest {
    @Test void settingsPersistAndOnlyAffectNewRounds() {
        var clock = new java.util.concurrent.atomic.AtomicLong();
        var core = new FocusCore(clock::get,clock::get);
        var prefs = new Preferences(60,3,12,2,false);
        assertThrows(IllegalArgumentException.class, () -> new Preferences(0,0,12,2,true));
        core.configure(prefs);
        for (int i=0;i<2;i++) {
            core.start("阅读","阅读",1);
            core.configure(new Preferences(120,5,15,4,true));
            for (int j=0;j<3;j++) {
                clock.addAndGet(20000);
                core.pulse();
            }
            assertEquals(i==0 ? 3 : 12,core.snapshot().breakMinutes());
        }
        var mapper = new JsonMapper();
        var copy = new FocusCore();
        copy.restore(mapper.readValue(mapper.writeValueAsBytes(core.snapshot()),State.class));
        assertEquals(prefs,copy.snapshot().preferences());
        assertEquals(120,mapper.readValue("{\"phase\":\"IDLE\",\"history\":[]}", State.class).preferences().goal());
    }

    @Test void delayedPulseAndDuplicateEndSettleOnce() {
        var clock = new java.util.concurrent.atomic.AtomicLong();
        var timer = new FocusCore(clock::get, clock::get);
        timer.start("测试", "阅读", 1);
        for (int i = 0; i < 3; i++) {
            clock.addAndGet(21000);
            timer.pulse();
        }
        timer.command(timer.snapshot().current().id(), Command.END);
        assertEquals(Phase.COMPLETED, timer.snapshot().phase());
        assertEquals(60000, timer.snapshot().current().duration());
        assertEquals(1, timer.snapshot().history().size());
        assertTrue(timer.snapshot().current().complete());
    }

    @Test void repeatCommandsAndResume() {
        var core = new FocusCore();
        assertThrows(IllegalArgumentException.class, () -> core.start("", "", -1));
        core.start("", "阅读", 25);
        String id = core.snapshot().current().id();
        core.start("重复", "阅读", 15);
        core.command(id, Command.PAUSE);
        assertEquals(Phase.PAUSED, core.snapshot().phase());
        core.command(id, Command.RESUME);
        core.command(id, Command.END);
        core.command(id, Command.END);
        assertEquals(1, core.snapshot().history().size());
        assertEquals(2, core.snapshot().current().segments().size());
        assertFalse(core.snapshot().current().complete());
        core.command(id, Command.REST);
        assertEquals(Phase.RESTING, core.snapshot().phase());
    }

    @Test void restartPausesUnfinishedRound() {
        var core = new FocusCore();
        core.start("测试", "阅读", 1);
        var mapper = new JsonMapper();
        var resumed = new FocusCore();
        resumed.restore(mapper.readValue(mapper.writeValueAsBytes(core.snapshot()), State.class));
        assertEquals(Phase.PAUSED, resumed.snapshot().phase());
        assertEquals(core.snapshot().current().id(), resumed.snapshot().current().id());
    }

    @Test void staleAndInvalidCommandsDoNotMutateTheCurrentRound() {
        var core = new FocusCore();
        FocusControlService control = core;
        FocusQueryService query = core;
        assertThrows(IllegalArgumentException.class, () -> control.start(null, "", 1));
        assertThrows(IllegalArgumentException.class, () -> control.start("", null, 1));
        assertThrows(IllegalArgumentException.class, () -> control.start("", "", 181));
        control.start("  ", "其他", 0);
        control.command("old", Command.END);
        assertEquals(Phase.FOCUSING, query.snapshot().phase());
        assertEquals("自由专注", query.snapshot().current().name());
        assertThrows(UnsupportedOperationException.class, () -> query.snapshot().current().segments().clear());
        assertThrows(IllegalArgumentException.class, () -> new Segment(2, 1));
    }

    @Test void gapPausesAtLastTickAndResumeClearsWarning() {
        var clock = new java.util.concurrent.atomic.AtomicLong();
        var core = new FocusCore(clock::get, clock::get);
        core.start("测试", "阅读", 1);
        clock.set(1000);
        core.pulse();
        clock.set(40000);
        core.pulse();
        assertEquals(Phase.PAUSED, core.snapshot().phase());
        assertEquals(1000, core.snapshot().current().duration());
        assertFalse(core.snapshot().warning().isEmpty());
        core.command(core.snapshot().current().id(), Command.RESUME);
        assertTrue(core.snapshot().warning().isEmpty());
    }

    @Test void saveFailureCleansTemporaryFileAndCanRetry(@TempDir Path dir) throws Exception {
        var store = new FocusStore(dir);
        assertTrue(store.load().isEmpty());
        var file = Files.createDirectory(dir.resolve("focus.json"));
        var state = new FocusCore().snapshot();
        assertThrows(java.io.IOException.class, () -> store.save(state));
        try (var paths = Files.list(dir)) {
            assertEquals(java.util.List.of(file), paths.toList());
        }
        Files.delete(file);
        store.save(state);
        assertEquals(state, store.load().orElseThrow());
        Files.writeString(file, "null");
        assertThrows(java.io.IOException.class, store::load);
        assertEquals("null", Files.readString(file));
    }
}
