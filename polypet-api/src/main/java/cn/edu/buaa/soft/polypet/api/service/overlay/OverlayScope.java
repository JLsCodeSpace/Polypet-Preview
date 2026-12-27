package cn.edu.buaa.soft.polypet.api.service.overlay;

import cn.edu.buaa.soft.polypet.api.Disposable;

/** 一次启动的请求集合。相同本地 ID 的新注册替换旧注册，撤销集合会同时撤销全部内容。 */
public interface OverlayScope extends Disposable {
    /** 提交短通知，超时后自动从集合移除。 */
    OverlayHandle showNotice(String id, Notice notice);

    /** 注册可原位更新的状态。 */
    StatusHandle showStatus(String id, OverlayStatus status);

    /** 提交卡片工厂，每次注册仅创建一次内容。 */
    CardHandle showCard(String id, CardSpec card);
}
