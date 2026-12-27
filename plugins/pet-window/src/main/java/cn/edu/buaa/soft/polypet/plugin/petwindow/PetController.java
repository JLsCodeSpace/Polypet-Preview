package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.pet.PetClick;
import javafx.animation.AnimationTimer;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/**
 * 在 JavaFX 线程上把桌宠的各部分组装起来并协调它们：身体状态（{@link PetBody}）、绘制（{@link SpriteView}）、
 * 窗口（{@link PetWindow}）、拖动（{@link DragController}）、右键菜单（{@link PetMenu}）和位置记忆（{@link PlacementStore}）。
 *
 * <p>除 {@link #hud()}、{@link #menu()}、{@link #isShown()}、{@link #menuOpen()} 外，所有方法只能在 JavaFX 线程上调用；
 * 其他线程经 {@link PetService} 转过来。窗口打开之前或关闭之后，输入和动作请求都直接忽略。
 */
final class PetController {

    private static final String SWALLOW = "swallow";

    private final Context ctx;
    private final CharacterPack character;
    private final double scale;
    private final PlacementStore placements;
    private final LongSupplier clock;
    private final OrderedSlot<Node> hud;
    private final OrderedSlot<MenuItem> menuItems;
    private final PetMenu menu;
    private final FileDropController fileDrops;
    private volatile boolean shown;

    private PetBody body;
    private SpriteView sprite;
    private StackPane content;
    private StackPane hudLayer;
    private Region dropHighlight;
    private PetWindow window;
    private AnimationTimer timer;
    private int pendingSwallows;

    /**
     * @param ctx        本条目的上下文
     * @param character  要显示的角色包
     * @param scale      显示倍数
     * @param placements 位置记忆
     * @param clock      纳秒时钟，与 {@link System#nanoTime()} 同源
     */
    PetController(Context ctx, CharacterPack character, double scale, PlacementStore placements, LongSupplier clock) {
        this.ctx = Objects.requireNonNull(ctx, "上下文");
        this.character = Objects.requireNonNull(character, "角色包");
        this.scale = scale;
        this.placements = Objects.requireNonNull(placements, "位置记忆");
        this.clock = Objects.requireNonNull(clock, "时钟");
        this.hud = new OrderedSlot<>(ctx, node -> 0, this::refreshHud);
        this.menuItems = new OrderedSlot<>(ctx, MenuItem::order, () -> { });
        this.menu = new PetMenu(menuItems, ctx.logger());
        this.fileDrops = new FileDropController(ctx, this::beginFileHover, this::endFileHover,
                () -> pendingSwallows = 0);
    }

    /** 叠加在桌宠身上的节点插槽。任何线程都可以调用。 */
    OrderedSlot<Node> hud() {
        return hud;
    }

    /** 右键菜单插槽。任何线程都可以调用。 */
    OrderedSlot<MenuItem> menu() {
        return menuItems;
    }

    /** 注册外部文件接收者。任何线程都可以调用。 */
    Disposable registerFileDrop(String hoverAction, Predicate<List<Path>> receiver) {
        return fileDrops.register(hoverAction, receiver);
    }

    /** 窗口是否可见。任何线程都可以调用。 */
    boolean isShown() {
        return shown;
    }

    /** 右键菜单是否打开着。任何线程都可以调用。 */
    boolean menuOpen() {
        return menu.isOpen();
    }

    /** 创建窗口并显示在上次的位置；已打开时什么也不做。 */
    void open() {
        if (window != null) {
            return;
        }
        long now = clock.getAsLong();
        body = new PetBody(Clips.of(character), new Blinker(RandomGenerator.getDefault(), now), now);
        sprite = new SpriteView(character, ctx.logger());
        hudLayer = new StackPane();
        hudLayer.setPickOnBounds(false);
        dropHighlight = new Region();
        dropHighlight.setMouseTransparent(true);
        dropHighlight.setVisible(false);
        dropHighlight.setStyle("-fx-border-color: #53d9ff; -fx-border-width: 3; -fx-border-radius: 15;");
        content = new StackPane(sprite.node(), dropHighlight, hudLayer);
        window = new PetWindow("Polypet · " + character.displayName(), content, character.cellSize(),
                character.baseline(), scale, stylesheet(), this::hide, fileDrops);
        new DragController(content, window, new DragListener());
        content.setOnContextMenuRequested(event -> {
            menu.show(content, event.getScreenX(), event.getScreenY());
            event.consume();
        });
        timer = new FrameTimer();
        refreshHud();
        sprite.show(body.pose(now), now);
        window.open(placements.load().orElse(Placement.DEFAULT));
        timer.start();
        shown = true;
    }

    /** 只替换绘制层，窗口、插槽和正在播放的动作都保留。动作表已由 {@link PetService} 校验；窗口没有打开时什么也不做。 */
    void changeAppearance(CharacterPack look) {
        if (window == null) {
            return;
        }
        long now = clock.getAsLong();
        SpriteView next = new SpriteView(look, ctx.logger());
        next.show(body.pose(now), now);
        content.getChildren().set(0, next.node());
        sprite.close();
        sprite = next;
        window.rename(look.displayName());
    }

    /** 关闭窗口并停止动画；没有打开时什么也不做。 */
    void close() {
        if (window == null) {
            return;
        }
        timer.stop();
        menu.close();
        sprite.close();
        window.close();
        hudLayer.getChildren().clear();
        hudLayer = null;
        content = null;
        dropHighlight = null;
        window = null;
        pendingSwallows = 0;
        shown = false;
    }

    /** 显示窗口。 */
    void show() {
        if (window != null) {
            window.show();
            timer.start();
            shown = true;
        }
    }

    /** 隐藏窗口；隐藏期间不画动画，但仍然接收输入。 */
    void hide() {
        if (window != null) {
            menu.close();
            window.hide();
            timer.stop();
            shown = false;
        }
    }

    /** 按下一个键或鼠标键。 */
    void tap() {
        if (body != null && !body.isPlaying(SWALLOW)) {
            long now = clock.getAsLong();
            body.tap(now);
            // 保留在两次绘制之间已松开的短按。拖动、文件悬停等未接受的按下不触发。
            if (shown) {
                if (body.isPlaying(CharacterPack.TAP_LEFT)) sprite.tap(CharacterPack.TAP_LEFT, now);
                else if (body.isPlaying(CharacterPack.TAP_RIGHT)) sprite.tap(CharacterPack.TAP_RIGHT, now);
            }
        }
    }

    /** 松开一个键；{@code allUp} 表示已全部松开。 */
    void release(boolean allUp) {
        if (body != null) {
            body.release(allUp, clock.getAsLong());
        }
    }

    /** 播放一次动作；动作名已由 {@link PetService} 校验。 */
    void play(String action) {
        if (body != null) {
            if (SWALLOW.equals(action)) {
                pendingSwallows++;
            } else {
                body.play(action, clock.getAsLong());
            }
        }
    }

    private void beginFileHover(String action) {
        dropHighlight.setVisible(true);
        if (character.animation(action).isPresent()) {
            body.hold(action, clock.getAsLong());
        }
    }

    private void endFileHover() {
        dropHighlight.setVisible(false);
        body.endHold(clock.getAsLong());
    }

    private void refreshHud() {
        if (hudLayer == null) {
            return;
        }
        try {
            hudLayer.getChildren().setAll(hud.items());
        } catch (IllegalArgumentException duplicate) {
            ctx.logger().warn("桌宠身上的部件无法显示（同一个节点只能加一次）", duplicate);
        }
    }

    /**
     * 以 data URI 读入菜单样式表；读不到时返回 {@code null}，菜单用 JavaFX 默认样式。
     *
     * <p>不把 jar 内资源的地址直接交给 JavaFX：JavaFX 会经 JDK 的 jar 缓存打开插件 jar 且一直不关，
     * 类加载器关闭后影子副本仍被占用，退出时删不掉，热重载时也换不掉。
     */
    private String stylesheet() {
        try (InputStream css = PetController.class.getResourceAsStream("pet-menu.css")) {
            if (css == null) {
                ctx.logger().warn("缺少菜单样式表，使用默认样式");
                return null;
            }
            return "data:text/css;base64," + Base64.getEncoder().encodeToString(css.readAllBytes());
        } catch (IOException failure) {
            ctx.logger().warn("菜单样式表无法读取，使用默认样式", failure);
            return null;
        }
    }

    /** 每个画面帧推进一次身体状态并重画；出错时停下动画并记录，避免每帧都报同一个错。 */
    private final class FrameTimer extends AnimationTimer {
        @Override
        public void handle(long ignored) {
            try {
                long now = clock.getAsLong();
                Pose pose = body.pose(now);
                if (pendingSwallows > 0 && !dropHighlight.isVisible() && !SWALLOW.equals(pose.action())
                        && body.play(SWALLOW, now)) {
                    pendingSwallows--;
                    pose = body.pose(now);
                }
                sprite.show(pose, now);
            } catch (RuntimeException failure) {
                stop();
                ctx.logger().error("桌宠动画出错，已停止播放", failure);
            }
        }
    }

    /** 拖动时身体进入"被拖动"，松手后保存位置；单击交给 {@code pet/click} 的认领者。 */
    private final class DragListener implements DragController.Listener {
        @Override
        public void dragStarted() {
            menu.close();
            body.dragStarted(clock.getAsLong());
        }

        @Override
        public void dropped() {
            body.dragEnded(clock.getAsLong());
            placements.save(window.settle());
        }

        @Override
        public void clicked(double screenX, double screenY) {
            ctx.ui(() -> ctx.bail(Pet.CLICK, new PetClick(screenX, screenY)));
        }
    }
}
