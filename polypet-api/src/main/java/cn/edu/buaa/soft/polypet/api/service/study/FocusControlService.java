package cn.edu.buaa.soft.polypet.api.service.study;

import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.Preferences;

/** 专注窗口使用的写入接口。查询方只需依赖 FocusQueryService。 */
public interface FocusControlService {
    /** 供插件清单和运行时按同一名称绑定。 */
    ServiceKey<FocusControlService> KEY = ServiceKey.of("focus-control", FocusControlService.class);

    /** 依次表示暂停、继续、结束任务、开始休息和返回首页。 */
    enum Command {
        /** 冻结当前进度。 */
        PAUSE,
        /** 从暂停处继续。 */
        RESUME,
        /** 结算当前任务。 */
        END,
        /** 按本轮结果安排休息。 */
        REST,
        /** 离开结算页或跳过休息。 */
        DISMISS
    }

    /**
     * 仅在空闲时更新偏好，其他阶段忽略。
     * @param preferences 新偏好
     * @throws NullPointerException 空闲时偏好为空
     */
    void configure(Preferences preferences);

    /**
     * 新建一轮，任务或休息进行中时忽略重复开始。
     * @param name 任务名，空白时使用默认名称
     * @param category 任务分类
     * @param minutes 正计时为 0，倒计时为 1 至 180 分钟
     * @throws IllegalArgumentException 接受开始时名称超过 50 个字符、参数为 null 或时长越界
     */
    void start(String name, String category, int minutes);

    /**
     * 过期 ID 或当前阶段不支持的命令不改变任务。
     * @param id 目标任务 ID
     * @param command 请求的操作
     * @throws NullPointerException 命令为空
     */
    void command(String id, Command command);
}
