package cn.edu.buaa.soft.polypet.api.service.study;

import cn.edu.buaa.soft.polypet.api.ServiceKey;

/** 从完成面板定位一轮专注。 */
public interface ReportViewService {
    /** 单轮详情窗口的可选服务键。 */
    ServiceKey<ReportViewService> KEY = ServiceKey.of("report-view", ReportViewService.class);

    /**
     * 在界面线程打开报告，找不到任务时回到当天日报。
     * @param sessionId 任务 ID，传入 null 打开当天日报
     */
    void open(String sessionId);
}
