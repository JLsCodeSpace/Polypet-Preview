package cn.edu.buaa.soft.polypet.api.service.overlay;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/** 有限时长的通知。非空合并键只在当前作用域内有效，动作由本地插件提供。 */
public record Notice(String title, String body, Level level, List<Action> actions,
                     Duration timeout, String mergeKey) {
    /** 决定样式及排队优先级。 */
    public enum Level { INFO, SUCCESS, WARNING, ERROR }

    /** 点击后由贡献者执行的操作。 */
    public record Action(String label, Runnable run) {
        /** 按钮必须有文字并可执行。 */
        public Action {
            if (Objects.requireNonNull(label).isBlank()) throw new IllegalArgumentException("缺少操作文字");
            Objects.requireNonNull(run);
        }
    }

    /** 对操作列表做防御性复制，拒绝无法显示的通知。 */
    public Notice {
        Objects.requireNonNull(body);
        Objects.requireNonNull(level);
        actions = List.copyOf(actions);
        Objects.requireNonNull(mergeKey);
        if (Objects.requireNonNull(title).isBlank() || timeout.isNegative() || timeout.isZero()
                || timeout.compareTo(Duration.ofDays(1)) > 0) {
            throw new IllegalArgumentException("通知标题或展示时长无效");
        }
    }
}
