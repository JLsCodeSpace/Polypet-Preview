package cn.edu.buaa.soft.polypet.api.service.character;

import javafx.scene.Node;

/**
 * 窗口独占的实时绘制策略。所有调用都在 JavaFX 线程，时间为同一单调时钟的纳秒值。
 * 复用窗口的动画时钟，隐藏时不绘制，恢复时可能跨过很长时间。
 * 实现抛出运行时异常时，窗口释放该实例并回退到帧动画。
 */
public interface CharacterRenderer extends AutoCloseable {
    /**
     * 返回固定节点，使用角色格子的本地坐标，原点在左上角。
     * 窗口在首次绘制前将可调整大小的节点设为原始格子尺寸，统一处理显示缩放。
     */
    Node node();

    /** 收到状态机接受的敲击（TAP_LEFT 或 TAP_RIGHT），包括两次绘制间已松开的短按。 */
    default void tap(String action, long now) {}

    /** 每次绘制都调用。返回 true 显示本节点，false 由窗口绘制该动作的原始帧。 */
    boolean render(String action, int frame, boolean eyesClosed, long now);

    /** 窗口关闭或绘制失败时调用一次，释放实例持有的资源。 */
    @Override default void close() {}
}
