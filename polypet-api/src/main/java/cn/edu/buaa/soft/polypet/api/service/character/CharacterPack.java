package cn.edu.buaa.soft.polypet.api.service.character;

import cn.edu.buaa.soft.polypet.api.ServiceKey;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javafx.geometry.Dimension2D;

/**
 * 一个角色包（服务名 {@code character}）：把动作名映射到帧序列，并给出绘制所需的尺寸信息。
 *
 * <p>由 {@code character} 插件读取精灵图和动作表后提供，{@code pet-window} 据此绘制桌宠。
 * 新增角色只需提供新的精灵图和动作表，不改代码。取名 {@code CharacterPack} 是为了避免与 {@code java.lang.Character} 冲突。
 *
 * <p>实现应在 {@code apply} 中加载完全部图片后再 {@code provide}，因此所有方法都只是查询，
 * 可在任何线程调用，返回值不可变。
 */
public interface CharacterPack {

    /** 当前角色的服务键。每个角色插件都提供它，桌宠窗口据此绘制，所以同时只能启用一个角色。 */
    ServiceKey<CharacterPack> KEY = ServiceKey.of("character", CharacterPack.class);

    /**
     * 某个角色专属的服务键，如 {@code character-shi-xiao-xin}。角色插件同时提供 {@link #KEY} 和它。
     * 只适用于一个角色的扩展（例如士小信 Neon）注入它，换成别的角色时就会自动停下，换回来再恢复。
     *
     * @param pack 角色包名，由小写字母、数字和连字符组成
     * @throws NullPointerException     包名为 {@code null}
     * @throws IllegalArgumentException 包名含有服务名不允许的字符
     */
    static ServiceKey<CharacterPack> keyOf(String pack) {
        return ServiceKey.of(KEY.name() + "-" + Objects.requireNonNull(pack, "角色包名"), CharacterPack.class);
    }

    /** 待机（循环）。每个角色包都必须提供。 */
    String IDLE = "idle";

    /** 敲击准备：两只鳍抬起。每个角色包都必须提供。 */
    String TAP_READY = "tap-ready";

    /** 画面左侧的鳍按下。每个角色包都必须提供。 */
    String TAP_LEFT = "tap-left";

    /** 画面右侧的鳍按下。每个角色包都必须提供。 */
    String TAP_RIGHT = "tap-right";

    /** 角色的显示名，如"士小信"。 */
    String displayName();

    /** 每一格的尺寸（像素），所有帧相同，如 192 × 208。 */
    Dimension2D cellSize();

    /** 脚底基线：从格子顶边到角色脚底的像素数，用于把桌宠"站"在屏幕底边或计数条上。 */
    double baseline();

    /** 本角色包支持的全部动作名，至少包含 {@link #IDLE}、{@link #TAP_READY}、{@link #TAP_LEFT}、{@link #TAP_RIGHT}。 */
    Set<String> actions();

    /**
     * 取得某个动作的动画。
     *
     * @param action 动作名
     * @return 该动作的动画；角色包没有这个动作时为空
     */
    Optional<Animation> animation(String action);
}
