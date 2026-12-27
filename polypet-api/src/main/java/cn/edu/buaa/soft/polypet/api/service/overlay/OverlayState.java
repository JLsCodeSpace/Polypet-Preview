package cn.edu.buaa.soft.polypet.api.service.overlay;

/** 完整展示在布局和可见性复核之后确认。系统折叠与用户收起分别处理。 */
public enum OverlayState {
    PENDING, VISIBLE, FOLDED, HIDDEN, COLLAPSED, DISPOSED
}
