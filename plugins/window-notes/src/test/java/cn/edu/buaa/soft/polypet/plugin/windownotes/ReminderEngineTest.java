package cn.edu.buaa.soft.polypet.plugin.windownotes;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static cn.edu.buaa.soft.polypet.plugin.windownotes.ForegroundWindowSource.Kind;
import static cn.edu.buaa.soft.polypet.plugin.windownotes.ForegroundWindowSource.Sample;
import static org.junit.jupiter.api.Assertions.*;

class ReminderEngineTest {
    private static final String EDITOR = "C:\\Editor\\Code.exe";
    private static final WindowSnapshot.Identity ID = new WindowSnapshot.Identity(8, 10, 1234);
    private static final WindowSnapshot A = new WindowSnapshot(ID, EDITOR, "● QOJ_9922.cpp - tasks - Code");
    private static final WindowSnapshot B = new WindowSnapshot(ID, EDITOR, "B.cpp - tasks - Code");
    private static final WindowSnapshot OTHER = new WindowSnapshot(new WindowSnapshot.Identity(9, 11, 2222),
            "D:\\Other\\Code.exe", A.title());

    private final ReminderEngine engine = new ReminderEngine();
    private final FakeSource source = new FakeSource();
    private final Note file = note(Binding.Scope.TITLE, Note.Frequency.ALWAYS);

    @Test
    void sameHandleNewTitleIsAnExitOnlyForDocument() {
        var application = note(Binding.Scope.APP, Note.Frequency.ALWAYS);
        engine.load(List.of(file, application));
        stay(A);
        assertEquals(List.of(file, application), engine.visible());
        engine.dismiss();
        stay(B);
        assertTrue(engine.visible().isEmpty());
        stay(A);
        assertEquals(List.of(file), engine.visible());
        stay(OTHER);
        assertTrue(engine.visible().isEmpty());
        stay(A);
        assertEquals(List.of(file, application), engine.visible());
    }

    @Test
    void titleUsesCaseInsensitiveLiteralAndExecutableIdentity() {
        assertTrue(file.binding().matches(A));
        assertFalse(file.binding().matches(OTHER));
        assertFalse(file.binding().matches(new WindowSnapshot(ID, EDITOR, "QOJ_9922Xcpp")));
        var literal = new Binding(Binding.Scope.TITLE, EDITOR, "[a]+.*", null);
        assertTrue(literal.matches(new WindowSnapshot(ID, EDITOR, "x[A]+.*y")));
        assertFalse(literal.matches(new WindowSnapshot(ID, EDITOR, "aa")));
        assertEquals("QOJ_9922.cpp", Binding.suggest(A.title()));
        assertEquals("x.cpp", Binding.suggest("*C:\\foo\\x.cpp* — IDE"));
    }

    @Test
    void saveWhileOnTargetRequiresRealExitAndDebouncesRapidSwitching() {
        stay(A);
        engine.observe(Sample.of(Kind.IGNORED));
        engine.saved(file);
        stay(A);
        assertTrue(engine.visible().isEmpty());
        step(B);
        stay(A);
        assertTrue(engine.visible().isEmpty());
        stay(B);
        step(A);
        assertTrue(engine.visible().isEmpty());
        step(A);
        assertEquals(List.of(file), engine.visible());
        engine.observe(Sample.of(Kind.IGNORED));
        assertEquals(List.of(file), engine.visible());
        engine.dismiss();
        engine.observe(Sample.of(Kind.IGNORED));
        engine.observe(Sample.of(Kind.UNKNOWN));
        stay(A);
        stay(A);
        assertTrue(engine.visible().isEmpty());
        engine.observe(Sample.of(Kind.DESKTOP));
        engine.observe(Sample.of(Kind.DESKTOP));
        stay(A);
        assertEquals(List.of(file), engine.visible());
    }

    @Test
    void failedReadHidesAndNeverArmsOrGuessesTarget() {
        var tracker = new TargetTracker();
        tracker.observe(Sample.external(A));
        tracker.observe(Sample.of(Kind.IGNORED));
        assertEquals(A, tracker.selected(source.windows()).orElseThrow());
        assertTrue(tracker.selected(List.of(B)).isEmpty());
        tracker.observe(Sample.of(Kind.UNKNOWN));
        assertTrue(tracker.selected(source.windows()).isEmpty());
        engine.load(List.of(file));
        stay(A);
        engine.observe(Sample.of(Kind.UNKNOWN));
        assertTrue(engine.visible().isEmpty());
        assertNull(engine.displayed(file.id()));
    }

    @Test
    void onceIsCompletedOnlyForActuallyPresentedPage() {
        var first = note(Binding.Scope.TITLE, Note.Frequency.ONCE);
        var second = note(Binding.Scope.TITLE, Note.Frequency.ONCE);
        engine.load(List.of(first, second));
        stay(A);
        assertEquals(List.of(first, second), engine.visible());
        var done = engine.displayed(first.id());
        assertEquals(Note.Status.COMPLETED, done.status());
        assertNull(engine.displayed(first.id()));
        stay(A);
        assertEquals(List.of(done, second), engine.visible());
        stay(B);
        assertNull(engine.displayed(second.id()));
        stay(A);
        assertEquals(List.of(second), engine.visible());
        engine.load(engine.all());
        stay(A);
        assertEquals(List.of(second), engine.visible());
    }

    @Test
    void handleReuseAndDeathNeverReviveWindowRule() {
        var rule = note(Binding.Scope.WINDOW, Note.Frequency.ALWAYS);
        assertTrue(rule.binding().matches(B));
        for (var identity : List.of(new WindowSnapshot.Identity(8, 10, 9999),
                new WindowSnapshot.Identity(8, 20, 1234), new WindowSnapshot.Identity(77, 10, 1234))) {
            assertFalse(rule.binding().matches(new WindowSnapshot(identity, EDITOR, A.title())));
        }
        engine.load(List.of(rule));
        stay(A);
        assertEquals(Set.of(ID), engine.instances());
        assertTrue(engine.expire(Set.of(ID)));
        assertTrue(engine.all().getFirst().binding().expired());
        stay(OTHER);
        stay(A);
        assertTrue(engine.visible().isEmpty());
    }

    @Test
    void pauseResumeRebindAndDelete() {
        stay(B);
        engine.saved(file.withStatus(Note.Status.PAUSED));
        stay(A);
        assertTrue(engine.visible().isEmpty());
        engine.saved(file);
        stay(A);
        assertTrue(engine.visible().isEmpty());
        stay(OTHER);
        stay(A);
        assertEquals(List.of(file), engine.visible());
        engine.remove(file.id());
        assertTrue(engine.visible().isEmpty());
    }

    @Test
    void rejectsEmptyContentAndKeyword() {
        assertThrows(IllegalArgumentException.class, () -> new Binding(Binding.Scope.TITLE, EDITOR, " \n ", ID));
        assertThrows(IllegalArgumentException.class, () -> new Note(file.id(), file.binding(), " \n ", null,
                Note.Frequency.ALWAYS, Note.Status.ACTIVE));
        assertDoesNotThrow(() -> new Note(file.id(), file.binding(), "", UUID.randomUUID(),
                Note.Frequency.ALWAYS, Note.Status.ACTIVE));
    }

    private Note note(Binding.Scope scope, Note.Frequency frequency) {
        var rule = new Binding(scope, EDITOR.toUpperCase(), "qoj_9922.CPP", ID);
        return new Note(UUID.randomUUID(), rule, "下一步", null, frequency, Note.Status.ACTIVE);
    }

    private void step(WindowSnapshot window) {
        source.current = window;
        engine.observe(source.foreground());
    }

    private void stay(WindowSnapshot window) {
        step(window);
        step(window);
    }

    private static final class FakeSource implements ForegroundWindowSource {
        private WindowSnapshot current;

        @Override public Sample foreground() { return Sample.external(current); }
        @Override public List<WindowSnapshot> windows() { return List.of(A, OTHER); }
        @Override public boolean alive(WindowSnapshot.Identity id) { return ID.equals(id); }
    }
}
