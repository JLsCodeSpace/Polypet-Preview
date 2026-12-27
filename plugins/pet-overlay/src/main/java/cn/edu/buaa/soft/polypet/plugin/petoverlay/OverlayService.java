package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import javafx.stage.Window;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** 合并跨线程请求。直接从 effect 提交最终清理，不能依赖已停止的普通界面队列。 */
final class OverlayService implements PetOverlay {
    private final Context ctx;
    private final AtomicBoolean queued = new AtomicBoolean();
    private final OverlayRegistry registry;
    private final OverlayScope diagnostics;
    private final WindowTracker tracker;
    private volatile boolean closed;
    private OverlayController controller;

    OverlayService(Context ctx) {
        this.ctx = ctx;
        registry = new OverlayRegistry(this::request,ctx.logger(),() -> System.nanoTime()/1_000_000, this::warn);
        diagnostics = registry.open(ctx.entryId(),ctx::ui);
        tracker = new WindowTracker(this::request, error ->
                ctx.logger().warn("无法读取 Windows 遮挡信息，已恢复整窗避让", error));
    }

    private void warn() {
        if (closed) return;
        diagnostics.showNotice("failed",new Notice("一项桌宠提示无法显示","请从右键菜单打开对应功能。",
                Notice.Level.WARNING,java.util.List.of(),java.time.Duration.ofSeconds(5),"failed"));
    }

    void start(Pet pet) {
        if (closed) return;
        controller = new OverlayController(ctx,registry,tracker,this::request);
        controller.start(pet);
    }

    @Override public OverlayScope open(String entryId, Consumer<Runnable> ui) {
        return registry.open(entryId,ui);
    }

    @Override public Disposable registerAvoidance(Window window) {
        Objects.requireNonNull(window);
        return ctx.effect(() -> {
            ctx.ui(() -> { if (!closed) tracker.register(window); });
            return () -> ctx.ui(() -> tracker.withdraw(window));
        });
    }

    private void request() {
        if (!closed && queued.compareAndSet(false,true)) {
            ctx.ui(() -> {
                queued.set(false);
                if (!closed && controller != null) controller.request();
            });
        }
    }

    void close() {
        closed = true;
        registry.close();
        ctx.ui(() -> {
            if (controller != null) controller.close();
            controller = null;
        });
    }
}
