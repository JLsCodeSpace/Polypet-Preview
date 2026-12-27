package cn.edu.buaa.soft.polypet.api;

/**
 * 界面扩展点：由界面的拥有者（如桌宠窗口、托盘）声明，其他插件往里添加内容。
 *
 * <p>例如 {@code pet.hud()} 是 {@code Slot<Node>}，计数条往里加一个节点；
 * {@code tray.menu()} 是 {@code Slot<MenuItem>}，插件中心往里加一个菜单项。
 * 拥有者卸载时，插槽和其中的全部内容一起消失。
 *
 * <p>内容里的回调（菜单项的 {@code action}、节点的事件处理器）属于贡献者：贡献者用自己的 {@code ctx.ui} 包装，
 * 拥有者调用时捕获异常并记日志，不当作自己的故障（见 {@link MenuItem}）。
 *
 * @param <T> 插槽接受的内容类型
 */
public interface Slot<T> {

    /**
     * 添加一项内容。任何线程都可以调用，拥有者负责转到 JavaFX 线程去更新界面。
     *
     * <p><b>返回值必须交给 {@link Context#track}</b>，这样贡献者卸载时内容会自动移除：
     * {@code ctx.track(pet.hud().add(bar))}。
     *
     * @param item 要添加的内容，不能为 {@code null}
     * @return 移除该内容的撤销函数（幂等）
     * @throws NullPointerException {@code item} 为 {@code null}
     */
    Disposable add(T item);
}
