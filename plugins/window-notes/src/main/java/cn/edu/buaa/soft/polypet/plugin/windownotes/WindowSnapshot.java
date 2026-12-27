package cn.edu.buaa.soft.polypet.plugin.windownotes;

import java.util.Objects;

/** 一次外部窗口采样。完整标题仅供本次匹配和用户选窗，永不写入清单。 */
record WindowSnapshot(Identity identity, String executable, String title) {
    record Identity(long handle, int pid, long started) {
        Identity {
            if (handle == 0 || pid == 0 || started <= 0) {
                throw new IllegalArgumentException("窗口身份不完整");
            }
        }
    }

    WindowSnapshot {
        Objects.requireNonNull(identity);
        if (executable.isBlank() || title.isBlank()) {
            throw new IllegalArgumentException("无法确认窗口信息");
        }
    }

    static String appName(String executable) {
        return executable.substring(Math.max(executable.lastIndexOf('\\'), executable.lastIndexOf('/')) + 1);
    }

    String display() {
        return appName(executable) + "   ·   " + title;
    }
}
