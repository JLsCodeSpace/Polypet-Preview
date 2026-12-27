package cn.edu.buaa.soft.polypet.plugin.filestaging;

import java.nio.file.Path;

/** 后台解析的来源和状态，桌面手势可直接使用。 */
record StagingRow(StagedEntry entry, FileStatus status, Path source, boolean movable) {
}
