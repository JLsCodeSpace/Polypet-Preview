package cn.edu.buaa.soft.polypet.api.service.pet;

/**
 * {@link Pet#CLICK} 的载荷：点击位置的屏幕坐标（JavaFX 坐标，已考虑显示缩放），
 * 便于认领者在点击处弹出界面（如表情扇面）。
 *
 * @param screenX 屏幕横坐标
 * @param screenY 屏幕纵坐标
 */
public record PetClick(double screenX, double screenY) {
}
