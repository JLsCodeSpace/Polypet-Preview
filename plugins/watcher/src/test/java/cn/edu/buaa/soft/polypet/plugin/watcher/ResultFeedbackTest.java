package cn.edu.buaa.soft.polypet.plugin.watcher;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static cn.edu.buaa.soft.polypet.plugin.watcher.TaskManager.State.*;

class ResultFeedbackTest {
    private TaskManager.Row row(String id, TaskManager.State state) {
        return new TaskManager.Row(id, "test", "", -1, state, 0);
    }

    @Test void mapsResultsAndRespectsIndependentSoundAndActionSettings() {
        var actions = new ArrayList<String>();
        var sounds = new AtomicInteger();
        var feedback = new ResultFeedback(() -> true, actions::add, sounds::incrementAndGet);
        var defaults = WatcherSettings.defaults();
        feedback.result(row("dl-1",SUCCESS), defaults);
        for (var state : List.of(LIVE, PAUSED, SUCCESS, PARTIAL, ERROR, LOST, STOPPED))
            feedback.result(row("web-oj-1", state), defaults);
        assertEquals(List.of("waving","jumping","review","failed","waiting"), actions);
        assertEquals(0, sounds.get());
        var config = new WatcherSettings(true,true,true,true,true,true,true,true,true,false,true,true,6,false);
        feedback.result(row("cmd-1",SUCCESS), config);
        assertEquals(0, sounds.get());
        feedback.result(row("cmd-2",ERROR), config);
        assertEquals(1, sounds.get());
        assertEquals(5, actions.size());
        var only=new WatcherSettings(true,true,true,true,true,true,true,true,true,true,true,true,6,false,
                WatcherSettings.Mode.ACTION,60);
        feedback.result(row("proc-2",ENDED),only);
        feedback.result(row("cmd-1",STALLED),only);
        assertEquals(List.of("waving","waiting"),actions.subList(5,7));
        assertEquals(1,sounds.get());
    }

    @Test void hiddenPetsAndUnsupportedActionsCannotBreakTheReminder() {
        var hidden = new ResultFeedback(() -> false, s -> fail(), () -> fail());
        assertTrue(hidden.preview(ResultFeedback.Reaction.SUCCESS).contains("隐藏"));
        var other = new ResultFeedback(() -> true, s -> {throw new IllegalArgumentException();}, () -> fail());
        assertTrue(other.preview(ResultFeedback.Reaction.LOST).contains("没有这个动作"));
        other.result(row("dl-1",SUCCESS), WatcherSettings.defaults());
    }
}
