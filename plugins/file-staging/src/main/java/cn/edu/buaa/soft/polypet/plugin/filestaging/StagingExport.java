package cn.edu.buaa.soft.polypet.plugin.filestaging;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 预检后流式读取文件，在写入完整后发布导出的副本。 */
final class StagingExport {
    private final StagingWork work;
    private final StagingFiles files;

    StagingExport(StagingWork work) {
        this.work = work;
        this.files = new StagingFiles(work);
    }

    List<PublishedFile> take(StagedEntry entry, Path directory, Path destination, boolean moving) throws IOException {
        Path source = entry.source(directory);
        validate(List.of(entry), directory, destination);
        try {
            return publishCopy(source, destination, true, moving).stream().toList();
        } catch (IOException failure) {
            throw new IOException("取出「" + entry.name() + "」时读取或写入失败", failure);
        }
    }

    List<PublishedFile> takeMultiple(List<StagedEntry> entries, Path directory, Path folder, boolean moving)
            throws IOException {
        validate(entries, directory, null);
        List<PublishedFile> published = new ArrayList<>();
        int written = 0;
        for (StagedEntry entry : entries) {
            try {
                takeUnique(entry, directory, folder, moving).ifPresent(published::add);
                written++;
            } catch (IOException failure) {
                throw new IOException("已写出 " + written + " 份。取出「" + entry.name()
                        + "」时读取或写入失败", failure);
            }
        }
        return published;
    }

    List<PublishedFile> zip(List<StagedEntry> entries, Path directory, Path destination, boolean moving) throws IOException {
        if (entries.isEmpty()) {
            throw new IOException("暂存区还没有可导出的条目");
        }
        validate(entries, directory, destination);
        return work.publish(destination, true, moving, temporary -> writeZip(entries, directory, temporary))
                .stream().toList();
    }

    private void validate(List<StagedEntry> entries, Path directory, Path destination) throws IOException {
        List<String> unavailable = new ArrayList<>();
        boolean targetExists = destination != null && Files.exists(destination);
        for (StagedEntry entry : entries) {
            work.checkActive();
            Path source = entry.source(directory);
            FileStatus status = FileStatus.inspect(source);
            if (status != FileStatus.READY) {
                unavailable.add("「" + entry.name() + "」" + status.label());
            } else if (targetExists && Files.isSameFile(source, destination)) {
                throw new IOException("目标位置是「" + entry.name() + "」的来源，请选择其他位置");
            }
        }
        if (!unavailable.isEmpty()) {
            throw new IOException("请重新定位或移除以下条目后重试：\n" + String.join("\n", unavailable));
        }
    }

    private Optional<PublishedFile> takeUnique(StagedEntry entry, Path directory, Path folder, boolean moving)
            throws IOException {
        Path source = entry.source(directory);
        String name = entry.name();
        for (int index = 1; ; index++) {
            work.checkActive();
            Path target = folder.resolve(index == 1 ? name : numberedName(name, index));
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            try {
                return publishCopy(source, target, false, moving);
            } catch (FileAlreadyExistsException collision) {
                // 文件名在发布前已被占用，接着尝试下一编号。
            }
        }
    }

    private Optional<PublishedFile> publishCopy(Path source, Path target, boolean replace, boolean moving)
            throws IOException {
        return work.publish(target, replace, moving, temporary -> files.copyToFile(source, temporary, moving));
    }

    private void writeZip(List<StagedEntry> entries, Path directory, Path temporary) throws IOException {
        List<String> names = archiveNames(entries);
        byte[] buffer = new byte[64 * 1024];
        try (var output = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary)),
                StandardCharsets.UTF_8)) {
            for (int index = 0; index < entries.size(); index++) {
                StagedEntry entry = entries.get(index);
                try {
                    work.checkActive();
                    output.putNextEntry(new ZipEntry(names.get(index)));
                    files.copyInto(entry.source(directory), output, buffer);
                    output.closeEntry();
                } catch (IOException failure) {
                    throw new IOException("打包「" + entry.name() + "」时读取或写入失败", failure);
                }
            }
        }
    }

    private static List<String> archiveNames(List<StagedEntry> entries) {
        Set<String> reserved = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        entries.forEach(entry -> reserved.add(entry.name()));
        var nextNumbers = new TreeMap<String, Integer>(String.CASE_INSENSITIVE_ORDER);
        List<String> names = new ArrayList<>(entries.size());
        for (StagedEntry entry : entries) {
            String name = entry.name();
            Integer number = nextNumbers.putIfAbsent(name, 2);
            if (number == null) {
                names.add(name);
                continue;
            }
            String candidate;
            do {
                candidate = numberedName(name, number++);
            } while (!reserved.add(candidate));
            nextNumbers.put(name, number);
            names.add(candidate);
        }
        return names;
    }

    private static String numberedName(String name, int number) {
        int extension = name.lastIndexOf('.');
        int split = extension > 0 ? extension : name.length();
        return name.substring(0, split) + " (" + number + ")" + name.substring(split);
    }
}
