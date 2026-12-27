package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** 把结果翻译成角色动作。只依赖 Pet，不要求用户安装某一款角色包。 */
final class ResultFeedback {
    enum Reaction {
        DOWNLOAD("下载完成", "waving"), SUCCESS("执行成功", "jumping"),
        PARTIAL("部分通过", "review"), FAILURE("执行失败", "failed"), LOST("同步中断", "waiting");

        final String label;
        private final String action;

        Reaction(String label, String action) {
            this.label = label;
            this.action = action;
        }
    }

    private final BooleanSupplier visible;
    private final Consumer<String> play;
    private final Runnable chime;

    ResultFeedback(Pet pet) {
        this(pet::isShown, pet::play, () -> java.awt.Toolkit.getDefaultToolkit().beep());
    }

    ResultFeedback(BooleanSupplier visible, Consumer<String> play, Runnable chime) {
        this.visible = visible;
        this.play = play;
        this.chime = chime;
    }

    // 真实结果遵守提醒开关。主动试播不写入历史，也不改变声音或开关。
    void result(TaskManager.Row row, WatcherSettings settings) {
        if (!settings.notifyFor(row.state())) return;
        Reaction reaction = switch (row.state()) {
            case SUCCESS -> row.id().startsWith("dl-") ? Reaction.DOWNLOAD : Reaction.SUCCESS;
            case ERROR -> Reaction.FAILURE;
            case PARTIAL -> Reaction.PARTIAL;
            case LOST, STALLED -> Reaction.LOST;
            case ENDED -> Reaction.DOWNLOAD;
            default -> null;
        };
        if (reaction == null) return;
        boolean only = settings.mode() == WatcherSettings.Mode.ACTION;
        if (only || settings.reactions()) preview(reaction);
        if (!only && settings.sound()) chime.run();
    }

    String preview(Reaction reaction) {
        if (!visible.getAsBoolean()) return "桌宠已隐藏，请先从托盘显示桌宠";
        try {
            play.accept(reaction.action);
            return "已请求试播「" + reaction.label + "」";
        } catch (IllegalArgumentException unavailable) {
            return "当前角色没有这个动作，仍可使用面板提醒";
        }
    }
}
