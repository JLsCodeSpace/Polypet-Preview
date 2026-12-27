package cn.edu.buaa.soft.polypet.plugin.watcher;

import static cn.edu.buaa.soft.polypet.plugin.watcher.TaskManager.State;

/** 来源适配器，统一终端和网页的状态语义。 */
final class TaskFeed {
    static TaskManager.Row command(String id, CommandTask task, long now) {
        State state = switch (task.phase()) {
            case SUCCESS -> State.SUCCESS;
            case FAILED -> State.ERROR;
            case CANCELLED -> State.STOPPED;
            default -> State.LIVE;
        };
        return new TaskManager.Row(id, task.name(), task.summary(), task.progress(), state, now);
    }

    static TaskManager.Row page(String id, PageTask task, long now) {
        State state = switch (task.status()) {
            case WATCHING -> State.LIVE;
            case CHANGED, ACCEPTED -> State.SUCCESS;
            case REJECTED, JUDGE_ERROR -> State.ERROR;
            case PARTIAL -> State.PARTIAL;
            case LOST -> State.LOST;
            case STOPPED -> State.STOPPED;
        };
        String detail = switch (task.status()) {
            case WATCHING -> "监看中";
            case CHANGED -> "文字已变化";
            case ACCEPTED -> "评测通过";
            case REJECTED -> "未通过";
            case PARTIAL -> "部分通过";
            case JUDGE_ERROR -> "评测异常";
            case LOST -> "监看中断";
            case STOPPED -> "已停止";
        };
        return new TaskManager.Row(id, task.name(), detail + "  ·  " + task.text(), -1, state, now);
    }
}
