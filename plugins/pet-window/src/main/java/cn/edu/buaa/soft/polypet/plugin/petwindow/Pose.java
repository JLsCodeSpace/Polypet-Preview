package cn.edu.buaa.soft.polypet.plugin.petwindow;

/**
 * 桌宠此刻的样子：显示哪个动作的第几帧，眼睛是否闭着。由 {@link PetBody} 算出，交给 {@link SpriteView} 绘制。
 *
 * @param action     动作名
 * @param frame      帧号，从 0 开始
 * @param eyesClosed 是否闭眼；动作没有闭眼帧时绘制方忽略它
 */
record Pose(String action, int frame, boolean eyesClosed) {
}
