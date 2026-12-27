package cn.edu.buaa.soft.polypet.api.service.overlay;

import cn.edu.buaa.soft.polypet.api.Disposable;
import java.util.function.Consumer;

/** 单次注册的身份。撤销幂等，撤销后所有操作失效。 */
public interface OverlayHandle extends Disposable {
    /** 查询最近一次已经确认的展示状态，撤销同步可见。 */
    OverlayState state();

    /** 在贡献者的界面队列先报告当前状态，随后仅报告变更。撤销后不再回调。 */
    Disposable onStateChanged(Consumer<OverlayState> listener);

    /** 暂时隐藏，保留内容。 */
    void hide();

    /** 重新申请展示，仍受空间和桌宠可见性约束。 */
    void show();
}
