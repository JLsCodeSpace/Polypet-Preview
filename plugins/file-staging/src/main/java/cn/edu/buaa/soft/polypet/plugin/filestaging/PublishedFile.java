package cn.edu.buaa.soft.polypet.plugin.filestaging;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** 从发布前的临时文件取得凭据，移动清理时用它核对目标。 */
record PublishedFile(Path path, BasicFileAttributes attributes, byte[] digest) {
    static PublishedFile capture(Path temporary, Path destination, StagingWork work) throws IOException {
        return new PublishedFile(destination, StagingFiles.regularAttributes(temporary), digest(temporary, work));
    }

    void verify(StagingWork work) throws IOException {
        verifyPresent();
        byte[] current;
        try {
            current = digest(path, work);
        } catch (IOException failure) {
            throw changed(failure);
        }
        verifyPresent();
        if (!MessageDigest.isEqual(digest, current)) {
            throw changed(null);
        }
    }

    PublishedFile afterPublish() throws IOException {
        BasicFileAttributes published = currentAttributes();
        if (!StagingFiles.sameFileKeySizeAndModifiedTime(attributes, published)) {
            throw changed(null);
        }
        // NTFS 可能沿用同名目标的创建时间，后续用发布后的属性复核。
        return new PublishedFile(path, published, digest);
    }

    void verifyPresent() throws IOException {
        if (!StagingFiles.sameFileState(attributes, currentAttributes())) {
            throw changed(null);
        }
    }

    private BasicFileAttributes currentAttributes() throws IOException {
        try {
            return StagingFiles.regularAttributes(path);
        } catch (IOException failure) {
            throw changed(failure);
        }
    }

    private IOException changed(IOException cause) {
        return new IOException("导出目标「" + path.getFileName() + "」已消失、发生变化或无法核对", cause);
    }

    private static byte[] digest(Path file, StagingWork work) throws IOException {
        MessageDigest sha256;
        try {
            sha256 = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        work.checkActive();
        try (var input = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                work.checkActive();
                sha256.update(buffer, 0, count);
            }
            return sha256.digest();
        }
    }
}
