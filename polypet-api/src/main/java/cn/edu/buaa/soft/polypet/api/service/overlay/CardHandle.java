package cn.edu.buaa.soft.polypet.api.service.overlay;

/** 卡片控制权。内容节点的事件由贡献者用自己的 ctx.ui 处理。 */
public interface CardHandle extends OverlayHandle {
    /** 用户主动收起，空间恢复时保持收起。 */
    void collapse();
    /** 主动展开并重新安排位置。 */
    void expand();
    /** 取消固定位置并恢复跟随。 */
    void follow();
    /** 在当前位置固定。 */
    void pin();
    /** 查询跟随偏好。 */
    boolean following();
    /** 内容换页或图片加载后重新测量，在新一帧确认前暂停可见回执。 */
    void refresh();
}
