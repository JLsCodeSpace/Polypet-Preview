package cn.edu.buaa.soft.polypet.api.service.study;

import cn.edu.buaa.soft.polypet.api.*;
import java.util.List;

/** 单个全局计时器，所有时间为 Unix 毫秒或毫秒时长。 */
public interface FocusQueryService {
    /** 专注状态的只读服务键。 */
    ServiceKey<FocusQueryService> KEY = ServiceKey.of("focus", FocusQueryService.class);
    /** 状态转换后广播完整快照，不随每秒计时广播。 */
    EventKey<State> CHANGED = EventKey.of("focus/changed", State.class);

    /** 空闲、计时、暂停、完成、休息及休息结束。 */
    enum Phase {
        /** 等待新建任务。 */
        IDLE,
        /** 累计有效时间。 */
        FOCUSING,
        /** 冻结当前进度。 */
        PAUSED,
        /** 本轮已结束，可开始休息。 */
        COMPLETED,
        /** 正在休息。 */
        RESTING,
        /** 休息计时已结束。 */
        REST_COMPLETED
    }
    /**
     * 一段连续专注。
     * @param start 起点（含）
     * @param end 终点（不含）
     */
    record Segment(long start, long end) {
        /** 拒绝结束早于开始的片段。 */
        public Segment {
            if (end < start) throw new IllegalArgumentException("专注片段倒置");
        }
    }

    /**
     * 一轮专注的不可变快照。
     * @param id 唯一任务标识
     * @param name 任务名
     * @param category 分类
     * @param plan 计划毫秒数，正计时为 0
     * @param end 结束时间，未结束为 0
     * @param complete 是否正常完成
     * @param segments 扣除暂停后的连续片段
     */
    record Round(String id, String name, String category, long plan, long end,
                 boolean complete, List<Segment> segments) {
        /** 固定任务标识与片段快照。刚开始的内部任务允许尚无片段。 */
        public Round {
            if (id == null || id.isBlank() || name == null || category == null || plan < 0) {
                throw new IllegalArgumentException("专注记录无效");
            }
            segments = List.copyOf(segments);
        }

        /**
         * 累加专注片段。
         * @return 实际专注毫秒数，不含暂停和休息
         */
        public long duration() { return segments.stream().mapToLong(s -> s.end - s.start).sum(); }
    }
    /**
     * 专注和休息偏好。
     * @param goal 每日目标分钟数，0 隐藏进度条
     * @param shortBreak 短休息分钟数
     * @param longBreak 长休息分钟数
     * @param interval 触发长休息的间隔轮数
     * @param hud 是否在桌宠上显示计时
     */
    record Preferences(int goal, int shortBreak, int longBreak, int interval, boolean hud) {
        /** 拒绝超出每日目标、休息时长和轮次范围的设置。 */
        public Preferences {
            if (goal < 0 || goal > 1440 || shortBreak < 1 || shortBreak > 60
                    || longBreak < 1 || longBreak > 90 || interval < 2 || interval > 10) {
                throw new IllegalArgumentException("专注设置超出范围");
            }
        }
    }

    /**
     * 一次读取的完整状态。
     * @param phase 当前阶段
     * @param current 当前任务，空闲时为空
     * @param remaining 倒计时或休息剩余毫秒，正计时为累计毫秒
     * @param history 已结束的任务列表
     * @param warning 恢复或保存提示，无提示时为空串
     * @param preferences 用户偏好
     */
    record State(Phase phase, Round current, long remaining, List<Round> history, String warning,
                 Preferences preferences) {
        /** 冻结历史，补齐旧版偏好。拒绝缺少阶段或缺少任务片段的损坏快照。 */
        public State {
            if (phase == null || (phase == Phase.IDLE) != (current == null)
                    || current != null && current.segments().isEmpty()) {
                throw new IllegalArgumentException("专注状态无效");
            }
            warning = warning == null ? "" : warning;
            history = List.copyOf(history);
            if (preferences == null) preferences = new Preferences(120, 5, 15, 4, true);
        }

        /**
         * 只有按计划完成的倒计时才推进长休息轮次。
         * @return 本轮对应的休息分钟数
         */
        public int breakMinutes() {
            if (current != null && current.complete() && current.plan() > 0
                    && history.stream().filter(r -> r.complete() && r.plan() > 0).count() % preferences.interval() == 0) {
                return preferences.longBreak();
            }
            return preferences.shortBreak();
        }
    }
    /**
     * 读取状态，不推进状态机。
     * @return 当前任务和不可变历史的快照
     */
    State snapshot();
}
