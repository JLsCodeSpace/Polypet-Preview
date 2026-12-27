package cn.edu.buaa.soft.polypet.plugin.filestaging;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/** 在后台依据文件系统属性检查来源。 */
enum FileStatus {
    READY("可用"),
    MISSING("路径失效"),
    NOT_A_FILE("不是普通文件"),
    UNREADABLE("文件不可读"),
    UNCHECKED("待检查");

    private final String label;

    FileStatus(String label) {
        this.label = label;
    }

    String label() {
        return label;
    }

    static FileStatus inspect(Path path) {
        try {
            if (!Files.readAttributes(path, BasicFileAttributes.class).isRegularFile()) {
                return NOT_A_FILE;
            }
            return Files.isReadable(path) ? READY : UNREADABLE;
        } catch (NoSuchFileException missing) {
            return MISSING;
        } catch (IOException | SecurityException inaccessible) {
            return UNREADABLE;
        }
    }
}
