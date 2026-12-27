package cn.edu.buaa.soft.polypet.api.service.overlay;

/** 长期状态，更新与可见性相互独立。 */
public interface StatusHandle extends OverlayHandle {
    /** 高频更新只绘制本帧最新值。 */
    void update(OverlayStatus status);
}
