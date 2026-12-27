package cn.edu.buaa.soft.polypet.plugin.filestaging;

import com.sun.jna.Platform;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.UserDefinedFileAttributeView;
import java.util.List;
import java.util.Objects;

/** 文件复制、保留原件信息及移动前的来源复核。 */
final class StagingFiles {
    private final StagingWork work;

    StagingFiles(StagingWork work) {
        this.work = work;
    }

    void copyFile(Path source, Path destination, boolean requireAttributes) throws IOException {
        work.write(destination, temporary -> copyToFile(source, temporary, requireAttributes));
    }

    void copyToFile(Path source, Path temporary, boolean requireAttributes) throws IOException {
        work.checkActive();
        Files.copy(source, temporary, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        work.checkActive();
        if (requireAttributes) {
            verifyCopiedAttributes(source, temporary);
        }
    }

    void moveToRecovery(Original original, Path destination, StagingWork.FileCheck verifyOutput) throws IOException {
        original.requireUnchanged();
        verifyOutput.check();
        try {
            work.moveAtomic(original.path(), destination);
        } catch (AtomicMoveNotSupportedException crossVolume) {
            copyFile(original.path(), destination, true);
            verifyOutput.check();
            original.finishCopy(destination, work, verifyOutput);
        }
    }

    private static void verifyCopiedAttributes(Path source, Path copy) throws IOException {
        if (!Files.getLastModifiedTime(source).equals(Files.getLastModifiedTime(copy))) {
            throw new IOException("目标文件系统未保留原文件的修改时间");
        }
        if (Files.getFileStore(source).supportsFileAttributeView(UserDefinedFileAttributeView.class)) {
            var original = Files.getFileAttributeView(source, UserDefinedFileAttributeView.class);
            var copied = Files.getFileAttributeView(copy, UserDefinedFileAttributeView.class);
            for (String name : original.list()) {
                if (copied == null || copied.size(name) != original.size(name)) {
                    throw new IOException("目标文件系统未完整保留原文件的附加数据");
                }
            }
        }
    }

    static List<String> streams(Path path) throws IOException {
        if (!supportsStreams(path)) {
            return List.of();
        }
        return Files.getFileAttributeView(path, UserDefinedFileAttributeView.class).list().stream().sorted().toList();
    }

    static boolean supportsStreams(Path path) throws IOException {
        return Files.getFileStore(path).supportsFileAttributeView(UserDefinedFileAttributeView.class);
    }

    static Path sourceKey(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException | SecurityException unavailable) {
            return path.toAbsolutePath().normalize();
        }
    }

    /** 取消复制时只清理本次创建的副本，Windows 只读属性可能随源文件一起复制。 */
    static void discardCopy(Path copy) throws IOException {
        try {
            Files.deleteIfExists(copy);
        } catch (AccessDeniedException denied) {
            var dos = Files.getFileAttributeView(copy, DosFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            if (dos == null || !dos.readAttributes().isReadOnly()) {
                throw denied;
            }
            dos.setReadOnly(false);
            Files.deleteIfExists(copy);
        }
    }

    void copyInto(Path source, OutputStream output, byte[] buffer) throws IOException {
        work.checkActive();
        try (InputStream input = Files.newInputStream(source)) {
            int length;
            while ((length = input.read(buffer)) != -1) {
                work.checkActive();
                output.write(buffer, 0, length);
            }
        }
    }

    static void requireOutsideData(Path path, Path directory) throws IOException {
        Path absolute = path.toAbsolutePath().normalize();
        Path parent = absolute.getParent();
        Path realDirectory = directory.toRealPath();
        if (absolute.startsWith(directory.toAbsolutePath().normalize())
                || (parent != null && parent.toRealPath().startsWith(realDirectory))
                || (Files.exists(absolute) && absolute.toRealPath().startsWith(realDirectory))) {
            throw new IOException("请选择暂存数据目录之外的文件位置");
        }
    }

    static BasicFileAttributes regularAttributes(Path path) throws IOException {
        BasicFileAttributes current = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!current.isRegularFile()) {
            throw new IOException("移动需要普通文件，文件链接可使用复制");
        }
        return current;
    }

    static boolean sameFileState(BasicFileAttributes before, BasicFileAttributes after) {
        return sameFileKeySizeAndModifiedTime(before, after) && before.creationTime().equals(after.creationTime());
    }

    static boolean sameFileKeySizeAndModifiedTime(BasicFileAttributes before, BasicFileAttributes after) {
        return Objects.equals(before.fileKey(), after.fileKey()) && before.size() == after.size()
                && before.lastModifiedTime().equals(after.lastModifiedTime());
    }

    record Original(Path path, BasicFileAttributes attributes) {
        static Original inspect(Path path) throws IOException {
            return new Original(path, regularAttributes(path));
        }

        void requireUnchanged() throws IOException {
            if (!sameFileState(attributes, regularAttributes(path))) {
                throw new IOException("原文件在复制期间发生变化");
            }
        }

        void finishCopy(Path copy, StagingWork work, StagingWork.FileCheck verifyOutput) throws IOException {
            work.checkActive();
            try {
                requireUnchanged();
                if (Platform.isWindows()) {
                    WindowsFileMove.finishCopy(this, copy, work, verifyOutput);
                } else {
                    if (Files.mismatch(path, copy) != -1) {
                        throw new IOException("原文件在复制期间发生变化");
                    }
                    verifyOutput.check();
                    work.commit(() -> {
                        requireUnchanged();
                        Files.move(path, copy, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    });
                }
            } catch (NoSuchFileException alreadyMoved) {
                if (!Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
                    throw alreadyMoved;
                }
            }
        }
    }
}
