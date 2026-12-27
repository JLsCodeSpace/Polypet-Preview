package cn.edu.buaa.soft.polypet.plugin.filestaging;

import javafx.scene.input.ClipboardContent;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 由后台核对后的条目生成拖放和剪贴板共用的文件列表。 */
record StagingFileSelection(List<StagingRow> rows, List<File> files, List<String> unavailable) {
    static StagingFileSelection capture(List<StagingRow> rows, boolean move, Set<UUID> shared) {
        var sources = new LinkedHashMap<Path, Path>();
        List<String> unavailable = new ArrayList<>();
        for (StagingRow row : rows) {
            Path name = row.source().getFileName();
            String label = "「" + row.entry().name() + "」";
            if (row.status() != FileStatus.READY) {
                unavailable.add(label + row.status().label());
            } else if (name == null || !row.entry().name().equals(name.toString())) {
                unavailable.add(label + "暂存文件名尚未就绪");
            } else if (move && shared.contains(row.entry().id())) {
                unavailable.add(label + "仍有未选中的条目引用原路径");
            } else if (move && !row.movable()) {
                unavailable.add(label + "可以复制，无法移动");
            } else {
                Path path = row.source();
                sources.putIfAbsent(move ? StagingFiles.sourceKey(path) : path, path);
            }
        }
        List<File> files = unavailable.isEmpty() ? sources.values().stream().map(Path::toFile).toList() : List.of();
        return new StagingFileSelection(List.copyOf(rows), files, List.copyOf(unavailable));
    }

    ClipboardContent content() {
        ClipboardContent content = new ClipboardContent();
        content.putFiles(files);
        return content;
    }
}
