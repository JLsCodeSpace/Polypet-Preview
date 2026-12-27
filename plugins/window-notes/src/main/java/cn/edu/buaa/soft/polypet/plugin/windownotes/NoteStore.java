package cn.edu.buaa.soft.polypet.plugin.windownotes;

import javafx.scene.image.Image;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 单个实例的磁盘事务。只有清单替换成功才发布新快照，损坏的原清单不会被空数据覆盖。 */
final class NoteStore {
    private static final int MAX_MANIFEST = 8 * 1024 * 1024;

    private final JsonMapper json = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING, EnumFeature.READ_ENUMS_USING_TO_STRING)
            .enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION)
            .build();
    private final Supplier<Path> directory;
    private final Consumer<String> warn;
    private final Publisher publisher;
    private Path root;
    private Map<UUID, Note> notes;
    private volatile boolean closed;

    NoteStore(Supplier<Path> directory, Consumer<String> warn) {
        this(directory, warn, (temp, target) -> Files.move(temp, target,
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING));
    }

    NoteStore(Supplier<Path> directory, Consumer<String> warn, Publisher publisher) {
        this.directory = directory;
        this.warn = warn;
        this.publisher = publisher;
    }

    List<Note> load() throws IOException {
        checkOpen();
        notes = null;
        root = directory.get();
        Path file = root.resolve("notes.json");
        var loaded = new LinkedHashMap<UUID, Note>();
        if (!Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_MANIFEST) {
                throw new IOException("清单不可读或过大");
            }
            try (var stream = Files.newInputStream(file)) {
                byte[] data = stream.readNBytes(MAX_MANIFEST + 1);
                if (data.length > MAX_MANIFEST) {
                    throw new IOException("清单过大");
                }
                Manifest manifest = json.readValue(data, Manifest.class);
                for (Note note : manifest.notes()) {
                    loaded.put(note.id(), note);
                }
            } catch (RuntimeException failure) {
                throw new IOException("清单格式损坏或版本不兼容");
            }
        }
        notes = loaded;
        return List.copyOf(loaded.values());
    }

    Image preview(UUID imageId) throws IOException {
        checkOpen();
        return NoteImages.preview(image(imageId));
    }

    void put(Note note, Image replacement) throws IOException {
        checkReady();
        Note old = notes.get(note.id());
        UUID previous = old == null ? null : old.imageId();
        boolean added = note.imageId() != null && !note.imageId().equals(previous);
        if (added != (replacement != null) || added && Files.exists(image(note.imageId()), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("截图与便签不一致");
        }
        var updated = new LinkedHashMap<>(notes);
        updated.put(note.id(), note);
        if (added) {
            write(image(note.imageId()), path -> NoteImages.encode(replacement, path));
        }
        try {
            commit(updated);
        } catch (IOException | RuntimeException failure) {
            if (added) {
                discard(image(note.imageId()));
            }
            throw failure;
        }
        if (previous != null && !previous.equals(note.imageId())) {
            discard(image(previous));
        }
    }

    /** 展示回执可能晚于用户的编辑或删除，不能把已经删除的便签重新写回来。 */
    void complete(Note completed) throws IOException {
        checkReady();
        Note current = notes.get(completed.id());
        if (completed.status() == Note.Status.COMPLETED
                && completed.withStatus(Note.Status.ACTIVE).equals(current)) {
            put(completed, null);
        }
    }

    void remove(UUID id) throws IOException {
        checkReady();
        var updated = new LinkedHashMap<>(notes);
        var old = updated.remove(id);
        if (old != null) {
            commit(updated);
            if (old.imageId() != null) {
                discard(image(old.imageId()));
            }
        }
    }

    private void commit(Map<UUID, Note> updated) throws IOException {
        var manifest = new Manifest(1, List.copyOf(updated.values()));
        byte[] bytes = json.writeValueAsBytes(manifest);
        if (bytes.length > MAX_MANIFEST) {
            throw new IOException("清单超过大小上限");
        }
        write(root.resolve("notes.json"), temporary -> Files.write(temporary, bytes));
        notes = updated;
    }

    private Path image(UUID id) {
        return root.resolve(Objects.requireNonNull(id) + ".png");
    }

    private void write(Path destination, Writer writer) throws IOException {
        checkOpen();
        Path temp = Files.createTempFile(root, ".window-notes-", ".tmp");
        try {
            writer.write(temp);
            synchronized (this) {
                checkOpen();
                publisher.publish(temp, destination);
            }
        } finally {
            discard(temp);
        }
    }

    private void discard(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | SecurityException failure) {
            warn.accept("未能清理便签的旧图片或临时文件");
        }
    }

    private void checkReady() throws IOException {
        checkOpen();
        if (notes == null) {
            throw new IOException("未成功加载便签，禁止覆盖");
        }
    }

    private void checkOpen() throws InterruptedIOException {
        if (closed || Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException();
        }
    }

    synchronized void close() {
        closed = true;
    }

    @FunctionalInterface
    interface Publisher {
        void publish(Path temp, Path target) throws IOException;
    }

    @FunctionalInterface
    private interface Writer {
        void write(Path file) throws IOException;
    }

    private record Manifest(int version, List<Note> notes) {
        Manifest {
            if (version != 1) {
                throw new IllegalArgumentException("不支持的清单版本");
            }
            var ids = new HashSet<UUID>();
            var images = new HashSet<UUID>();
            for (Note note : notes) {
                if (!ids.add(note.id()) || note.imageId() != null && !images.add(note.imageId())) {
                    throw new IllegalArgumentException("清单存在重复的标识");
                }
            }
        }
    }
}
