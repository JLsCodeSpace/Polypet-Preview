package cn.edu.buaa.soft.polypet.api.service.study;

import cn.edu.buaa.soft.polypet.api.ServiceKey;

/** 输入适配器提交设备类型与发生时刻，不接收键值。 */
public interface ActivityRecorder {
    /** 供插件清单和运行时按同一名称绑定。 */
    ServiceKey<ActivityRecorder> KEY = ServiceKey.of("activity-recorder", ActivityRecorder.class);

    /**
     * 断开时结束覆盖区间，重复通知不重复计时。
     * @param available 输入源是否在线
     */
    void connect(boolean available);

    /**
     * 离线、暂停或早于本次连接的事件直接忽略。
     * @param time 发生时间，Unix 毫秒
     * @param keyboard 键盘为真，鼠标为假
     * @param session 任务 ID，空串表示普通活动
     */
    void tap(long time, boolean keyboard, String session);
}
