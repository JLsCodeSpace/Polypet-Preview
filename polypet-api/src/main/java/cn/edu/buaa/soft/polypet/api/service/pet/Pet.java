package cn.edu.buaa.soft.polypet.api.service.pet;

import cn.edu.buaa.soft.polypet.api.BailKey;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.Slot;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import javafx.scene.Node;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

/**
 * 一只桌宠（服务名 {@code pet}），由 {@code pet-window} 提供。
 *
 * <p>其他插件通过它让桌宠做动作、显示或隐藏，并通过两个插槽往桌宠上加东西。
 * 所有方法可在任何线程调用，实现方负责转到 JavaFX 线程。
 */
public interface Pet {

    /** 服务键。 */
    ServiceKey<Pet> KEY = ServiceKey.of("pet", Pet.class);

    /**
     * 用户左键单击桌宠（不含拖动）时发出，谁先认领谁处理：监听器返回 {@code Boolean.TRUE} 表示认领，
     * 返回 {@code null} 放行。没有人认领时桌宠不做额外反应。
     *
     * <p>在 JavaFX 线程上分发，监听器可以直接改界面，但不能阻塞。
     */
    BailKey<PetClick, Boolean> CLICK = BailKey.of("pet/click", PetClick.class, Boolean.class);

    /**
     * 请求播放一次动作，播完回到待机。普通动作可打断当前动作，拖动窗口或保持文件悬停姿势时会忽略普通请求。
     * 吞咽（{@code swallow}）按请求次数排队，文件离开且桌宠可播放时依次开始。
     *
     * @param action 动作名，取值见 {@code CharacterPack.actions()}
     * @throws IllegalArgumentException 当前角色包没有这个动作
     */
    void play(String action);

    /**
     * 注册此桌宠的外部文件接收者。接收者在 JavaFX 线程收到不可变的路径列表，立即返回是否已接手，耗时工作须另行安排。
     * 悬停期间高亮桌宠，有对应动作时播放后保持末帧。撤销注册会结束悬停反馈。
     *
     * @param hoverAction 悬停时的动作名，角色包可省略该动作
     * @param receiver    文件路径接收者，成功接手返回 {@code true}
     * @return 可由调用方用 {@code ctx.track(...)} 托管的撤销句柄
     * @throws IllegalStateException 已有文件接收者
     * @throws UnsupportedOperationException 此桌宠实现未提供文件接收能力
     */
    default Disposable registerFileDrop(String hoverAction, Predicate<List<Path>> receiver) {
        throw new UnsupportedOperationException("当前桌宠不支持接收文件拖放");
    }

    /**
     * 换一种画法显示当前角色，例如把逐帧动画换成实时绘制。窗口、位置、插槽和正在播放的动作都保留，
     * 撤销后恢复角色原来的样子。实时绘制出错时显示 {@code look} 自带的帧动画，并写入错误日志。
     *
     * @param look 同一角色的另一种外观。格子尺寸、脚底基线、动作名，以及每个动作的帧数、闭眼帧和循环方式都要与当前角色相同
     * @return 恢复原外观的撤销句柄，由调用方用 {@code ctx.track(...)} 托管
     * @throws IllegalArgumentException      与当前角色不是同一套动作
     * @throws IllegalStateException         已经换了外观，要先撤销前一个
     * @throws UnsupportedOperationException 此桌宠实现不支持更换外观
     */
    default Disposable changeAppearance(CharacterPack look) {
        throw new UnsupportedOperationException("当前桌宠不支持更换外观");
    }

    /** 显示桌宠窗口；已显示时什么也不做。 */
    void show();

    /** 隐藏桌宠窗口；已隐藏时什么也不做。隐藏期间仍接收输入事件，只是不可见。 */
    void hide();

    /** 桌宠窗口当前是否可见。 */
    boolean isShown();

    /** 叠加在桌宠身上的节点（计数条、对话气泡等）。返回的插槽在本服务存续期间不变。 */
    Slot<Node> hud();

    /** 桌宠右键菜单。返回的插槽在本服务存续期间不变。 */
    Slot<MenuItem> menu();
}
