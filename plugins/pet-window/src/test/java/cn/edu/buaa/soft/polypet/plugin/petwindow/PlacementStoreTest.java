package cn.edu.buaa.soft.polypet.plugin.petwindow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlacementStoreTest {

    @TempDir
    private Path directory;

    private final FakeContext ctx = new FakeContext();

    @Test
    void firstRunHasNoPlacementAndNoWarning() {
        assertEquals(Optional.empty(), store().load());
        assertTrue(ctx.warnings.isEmpty());
    }

    @Test
    void savedPlacementIsReadBackAndNoTemporaryFileRemains() throws IOException {
        store().save(new Placement(1, 0.25, 1));

        assertEquals(Optional.of(new Placement(1, 0.25, 1)), store().load());
        try (Stream<Path> files = Files.list(directory)) {
            assertEquals(List.of(directory.resolve(PlacementStore.FILE_NAME)), files.toList());
        }
    }

    @Test
    void savingAgainReplacesThePreviousPlacement() {
        store().save(new Placement(0, 0.1, 0.1));
        store().save(new Placement(0, 0.9, 0.9));

        assertEquals(Optional.of(new Placement(0, 0.9, 0.9)), store().load());
    }

    @Test
    void unusableFilesFallBackToDefaultWithAWarning() throws IOException {
        for (String content : List.of("{ broken", "null", "{\"screen\":0,\"x\":0.5}", "{\"screen\":-1,\"x\":0.5,\"y\":0.5}",
                "{\"screen\":0,\"x\":0.5,\"y\":0.5,\"extra\":1}", "{\"screen\":0,\"x\":\"left\",\"y\":0.5}")) {
            ctx.warnings.clear();
            Files.writeString(directory.resolve(PlacementStore.FILE_NAME), content, StandardCharsets.UTF_8);

            assertEquals(Optional.empty(), store().load(), content);
            assertEquals(1, ctx.warnings.size(), content);
        }
    }

    @Test
    void ratiosOutsideTheRangeAreClampedNotRejected() throws IOException {
        Files.writeString(directory.resolve(PlacementStore.FILE_NAME), "{\"screen\":0,\"x\":1.7,\"y\":-3}");

        assertEquals(Optional.of(new Placement(0, 1, 0)), store().load());
    }

    @Test
    void writeFailureOnlyWarns() throws IOException {
        Path notADirectory = Files.writeString(directory.resolve("file"), "");
        PlacementStore store = new PlacementStore(() -> notADirectory, ctx.logger());

        store.save(Placement.DEFAULT);

        assertEquals(1, ctx.warnings.size());
    }

    @Test
    void missingDataDirectoryOnlyWarns() {
        PlacementStore store = new PlacementStore(() -> {
            throw new UncheckedIOException(new IOException("没有权限"));
        }, ctx.logger());

        assertEquals(Optional.empty(), store.load());
        store.save(Placement.DEFAULT);

        assertEquals(2, ctx.warnings.size());
    }

    private PlacementStore store() {
        return new PlacementStore(() -> directory, ctx.logger());
    }
}
