package cn.edu.buaa.soft.polypet.api.service.study;

import cn.edu.buaa.soft.polypet.api.ServiceKey;

/** 仅控制采集开关，不能向日报写入输入事件。 */
public interface ActivityControlService {
    /** 供插件清单和运行时按同一名称绑定。 */
    ServiceKey<ActivityControlService> KEY = ServiceKey.of("activity-control", ActivityControlService.class);

    /**
     * 暂停时结束覆盖区间，恢复时仅在输入源在线时重新计时，重复设置无副作用。
     * @param paused 是否暂停采集
     */
    void pause(boolean paused);
}
