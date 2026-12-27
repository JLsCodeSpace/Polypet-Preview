package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Slot;
import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import javafx.scene.Node;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * {@code pet} 服务：其他插件看到的桌宠。
 *
 * <p>它是 {@link PetController} 的线程安全门面：任何线程都可以调用，界面操作经本条目的 {@code ctx.ui} 转到 JavaFX 线程。
 * 动作名和外观在调用线程上就校验，因此调用方能立刻拿到 {@link IllegalArgumentException}，而不是在界面线程上悄悄失败。
 */
final class PetService implements Pet {

    private final Context ctx;
    private final CharacterPack character;
    private final PetController pet;
    private final AtomicBoolean changed = new AtomicBoolean();

    PetService(Context ctx, CharacterPack character, PetController pet) {
        this.ctx = Objects.requireNonNull(ctx, "上下文");
        this.character = Objects.requireNonNull(character, "角色包");
        this.pet = Objects.requireNonNull(pet, "桌宠");
    }

    @Override
    public void play(String action) {
        if (character.animation(action).isEmpty()) {
            throw new IllegalArgumentException(character.displayName() + "没有动作 " + action);
        }
        ctx.ui(() -> pet.play(action));
    }

    @Override
    public Disposable registerFileDrop(String hoverAction, Predicate<List<Path>> receiver) {
        return pet.registerFileDrop(hoverAction, receiver);
    }

    @Override
    public Disposable changeAppearance(CharacterPack look) {
        requireSameActions(Objects.requireNonNull(look, "外观"));
        // 在 effect 之外检查，调用方收到的就是这句原因，而不是内核统一包装的「获取资源失败」。
        if (!changed.compareAndSet(false, true)) {
            throw new IllegalStateException("桌宠已经换了外观，要先撤销前一个");
        }
        return ctx.effect(() -> {
            ctx.ui(() -> pet.changeAppearance(look));
            return () -> {
                changed.set(false);
                ctx.ui(() -> pet.changeAppearance(character));
            };
        });
    }

    /** 身体状态仍按原角色的动作表推进，两种外观的格子和帧必须一一对应。 */
    private void requireSameActions(CharacterPack look) {
        if (!character.cellSize().equals(look.cellSize()) || character.baseline() != look.baseline()
                || !character.actions().equals(look.actions())) {
            throw new IllegalArgumentException(look.displayName() + "的格子或动作与" + character.displayName() + "不同");
        }
        for (String action : character.actions()) {
            Animation original = character.animation(action).orElseThrow();
            Animation other = look.animation(action).orElseThrow();
            if (original.frames().size() != other.frames().size() || original.loop() != other.loop()
                    || original.hasBlinkFrames() != other.hasBlinkFrames()) {
                throw new IllegalArgumentException(look.displayName() + "的动作 " + action + " 与"
                        + character.displayName() + "不同");
            }
        }
    }

    @Override
    public void show() {
        ctx.ui(pet::show);
    }

    @Override
    public void hide() {
        ctx.ui(pet::hide);
    }

    @Override
    public boolean isShown() {
        return pet.isShown();
    }

    @Override
    public Slot<Node> hud() {
        return pet.hud();
    }

    @Override
    public Slot<MenuItem> menu() {
        return pet.menu();
    }
}
