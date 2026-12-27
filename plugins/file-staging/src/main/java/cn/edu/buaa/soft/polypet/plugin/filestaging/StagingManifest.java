package cn.edu.buaa.soft.polypet.plugin.filestaging;

import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** 同一份清单提交活跃条目和可恢复条目，读取时兼容只有活跃条目的旧格式。 */
record StagingManifest(int version, List<StagedEntry> entries, List<StagedEntry> recovery) {
    StagingManifest(List<StagedEntry> entries, List<StagedEntry> recovery) {
        this(2, entries, recovery);
    }

    StagingManifest {
        if (version != 2) {
            throw new IllegalArgumentException("未知的暂存清单版本");
        }
        entries = List.copyOf(entries);
        recovery = List.copyOf(recovery);
        var ids = new HashSet<UUID>();
        for (StagedEntry entry : entries) {
            if (!ids.add(entry.id())) {
                throw new IllegalArgumentException("暂存清单内有重复的条目 ID");
            }
        }
        for (StagedEntry entry : recovery) {
            if (!entry.isManaged() || !ids.add(entry.id())) {
                throw new IllegalArgumentException("可恢复的暂存条目无效");
            }
        }
    }

    static StagingManifest read(Path file, JsonMapper json) throws IOException {
        var tree = json.readTree(Files.readAllBytes(file));
        if (tree instanceof ObjectNode object && object.path("version").isInt()
                && object.path("version").intValue() == 1 && !object.has("recovery")) {
            object.put("version", 2);
            object.putArray("recovery");
        }
        return json.treeToValue(tree, StagingManifest.class);
    }
}
