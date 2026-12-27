package cn.edu.buaa.soft.polypet.plugin.windownotes;

import javafx.scene.image.WritableImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class NoteStoreTest {
    @TempDir Path dir;
    private final NoteStore store = new NoteStore(() -> dir, message -> fail(message));
    private final Binding binding = new Binding(Binding.Scope.TITLE, "C:\\Editor.exe", "example.cpp", null);
    private final UUID id = UUID.randomUUID();

    @Test
    void textAndImageRoundTripAndCleanup() throws IOException {
        assertEquals(List.of(), store.load());
        var original = note("第一行\n第二行", UUID.randomUUID());
        var pixels = new WritableImage(20, 15);
        pixels.getPixelWriter().setArgb(0, 0, 0xffe12346);
        store.put(original, pixels);
        assertEquals(List.of(original), store.load());
        assertEquals(0xffe12346, store.preview(original.imageId()).getPixelReader().getArgb(0, 0));
        var changed = note("", UUID.randomUUID());
        store.put(changed, pixels);
        assertFalse(Files.exists(image(original)));
        var done = changed.withStatus(Note.Status.COMPLETED);
        store.put(done, null);
        assertEquals(List.of(done), store.load());
        assertTrue(Files.exists(image(changed)));
        store.remove(id);
        assertEquals(List.of(), store.load());
        assertFalse(Files.exists(image(changed)));
    }

    @Test
    void instanceDoesNotSurviveRestartOrPersistHandles() throws IOException {
        var live = new Binding(Binding.Scope.WINDOW, "C:\\App.exe", "", new WindowSnapshot.Identity(301, 7, 98765));
        store.load();
        store.put(new Note(id, live, "内容", null, Note.Frequency.ALWAYS, Note.Status.ACTIVE), null);
        assertFalse(Files.readString(dir.resolve("notes.json")).contains("instance"));
        var recovered = store.load().getFirst();
        assertTrue(recovered.binding().expired());
        assertFalse(recovered.binding().matches(new WindowSnapshot(live.instance(), live.executable(), "文档")));
    }

    @Test
    void corruptOrUnsupportedDataRemainsUntouched() throws IOException {
        Path file = dir.resolve("notes.json");
        for (String bad : List.of("", "{oops", "null", "{\"version\":2,\"notes\":[]}",
                "{\"version\":1,\"notes\":[null]}", "{\"version\":1,\"notes\":[]}{}")) {
            Files.writeString(file, bad);
            assertThrows(IOException.class, store::load);
            assertThrows(IOException.class, () -> store.put(note("新", null), null));
            assertEquals(bad, Files.readString(file));
        }
    }

    @Test
    void missingOrMalformedImageDoesNotDropText() throws IOException {
        store.load();
        Note n = note("内容仍可用", UUID.randomUUID());
        store.put(n, new WritableImage(4, 4));
        Files.writeString(image(n), "bad PNG");
        assertThrows(IOException.class, () -> store.preview(n.imageId()));
        Files.delete(image(n));
        assertEquals(List.of(n), store.load());
        assertThrows(IOException.class, () -> store.preview(n.imageId()));
        store.put(note("文字", null), null);
        assertNull(store.load().getFirst().imageId());
    }

    @Test
    void failedPublishPreservesPreviousManifestImageAndDraft() throws IOException {
        store.load();
        var old = note("旧", UUID.randomUUID());
        store.put(old, new WritableImage(4, 4));
        var failing = new NoteStore(() -> dir, message -> fail(message), (temp, target) -> {
            if (target.endsWith("notes.json")) {
                throw new IOException("模拟磁盘拒绝替换");
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        });
        failing.load();
        var draft = note("新", UUID.randomUUID());
        var pixels = new WritableImage(8, 8);
        assertThrows(IOException.class, () -> failing.put(draft, pixels));
        assertThrows(IOException.class, () -> failing.remove(id));
        assertEquals(List.of(old), store.load());
        assertTrue(Files.exists(image(old)));
        assertFalse(Files.exists(image(draft)));
        try (var files = Files.list(dir)) {
            assertEquals(2, files.count());
        }
        store.put(draft, pixels);
        assertEquals(List.of(draft), store.load());
    }

    @Test
    void limitsBeforeDecodingAndRefusesWritesAfterStop() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> NoteImages.checkSize(Integer.MAX_VALUE, 4));
        assertThrows(IllegalArgumentException.class, () -> NoteImages.checkSize(5000, 5000));
        assertThrows(IllegalArgumentException.class, () -> NoteImages.checkSize(1, 0));
        assertDoesNotThrow(() -> NoteImages.checkSize(3840, 2160));
        store.load();
        store.close();
        assertThrows(IOException.class, () -> store.put(note("内容", null), null));
        assertFalse(Files.exists(dir.resolve("notes.json")));
    }

    @Test
    void lateConfirmationCannotOverwriteChangesOrRestoreDeletedNotes() throws IOException {
        store.load();
        var first = note("首次", null);
        var done = first.withStatus(Note.Status.COMPLETED);
        store.put(first, null);
        String manifest = Files.readString(dir.resolve("notes.json"));
        assertTrue(manifest.contains("\"TITLE\""));
        assertTrue(manifest.contains("\"ONCE\""));
        var changed = note("已改", null);
        store.put(changed, null);
        store.complete(done);
        assertEquals(List.of(changed), store.load());
        store.remove(id);
        store.complete(done);
        assertTrue(store.load().isEmpty());
    }

    private Path image(Note note) {
        return dir.resolve(note.imageId() + ".png");
    }

    private Note note(String text, UUID picture) {
        return new Note(id, binding, text, picture, Note.Frequency.ONCE, Note.Status.ACTIVE);
    }
}
