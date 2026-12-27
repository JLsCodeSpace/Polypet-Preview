package cn.edu.buaa.soft.polypet.plugin.windownotes;

import java.util.List;
import java.util.Optional;

/** 只在内存中保留最近的外部窗口。切到桌面或查询失败时放弃自动选择。 */
final class TargetTracker {
    private WindowSnapshot recent;

    void observe(ForegroundWindowSource.Sample sample) {
        if (sample.kind() != ForegroundWindowSource.Kind.IGNORED) {
            recent = sample.window();
        }
    }

    Optional<WindowSnapshot> selected(List<WindowSnapshot> visible) {
        return recent == null ? Optional.empty() : visible.stream().filter(recent::equals).findFirst();
    }
}
