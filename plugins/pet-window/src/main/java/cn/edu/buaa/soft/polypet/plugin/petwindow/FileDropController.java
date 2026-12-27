package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import javafx.scene.Scene;
import javafx.scene.input.DragEvent;
import javafx.scene.input.TransferMode;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** 将窗口收到的外部文件拖放交给一个接收者，拖放反馈只在 JavaFX 线程更新。 */
final class FileDropController {
    private final Context ctx;
    private final Consumer<String> entered;
    private final Runnable exited;
    private final Runnable unregistered;
    private final AtomicReference<Receiver> registered = new AtomicReference<>();
    private Receiver hovering;

    FileDropController(Context ctx, Consumer<String> entered, Runnable exited, Runnable unregistered) {
        this.ctx = ctx;
        this.entered = entered;
        this.exited = exited;
        this.unregistered = unregistered;
    }

    Disposable register(String hoverAction, Predicate<List<Path>> callback) {
        if (Objects.requireNonNull(hoverAction, "悬停动作").isBlank()) {
            throw new IllegalArgumentException("悬停动作不能为空");
        }
        Receiver receiver = new Receiver(hoverAction, Objects.requireNonNull(callback, "文件接收者"));
        return ctx.effect(() -> {
            if (!registered.compareAndSet(null, receiver)) {
                throw new IllegalStateException("桌宠已有文件拖放接收者");
            }
            return () -> {
                registered.compareAndSet(receiver, null);
                ctx.ui(() -> {
                    if (hovering == receiver) {
                        cancel();
                    }
                    if (registered.get() == null) {
                        unregistered.run();
                    }
                });
            };
        });
    }

    void attach(Scene scene) {
        // 使用场景边界，精灵和 HUD 间的命中节点变化不会反复进入和退出。
        scene.setOnDragEntered(event -> updateHover(eligible(event)));
        scene.setOnDragOver(this::over);
        scene.setOnDragExited(event -> cancel());
        scene.setOnDragDropped(this::drop);
    }

    void detach(Scene scene) {
        scene.setOnDragEntered(null);
        scene.setOnDragOver(null);
        scene.setOnDragExited(null);
        scene.setOnDragDropped(null);
        cancel();
    }

    void cancel() {
        if (hovering != null) {
            hovering = null;
            exited.run();
        }
    }

    private void over(DragEvent event) {
        Receiver receiver = eligible(event);
        updateHover(receiver);
        if (receiver != null) {
            event.acceptTransferModes(TransferMode.COPY);
            event.consume();
        }
    }

    private void drop(DragEvent event) {
        Receiver receiver = eligible(event);
        cancel();
        if (receiver == null || event.getTransferMode() != TransferMode.COPY) {
            return;
        }
        boolean accepted = false;
        try {
            List<Path> paths = event.getDragboard().getFiles().stream().map(File::toPath).toList();
            accepted = !paths.isEmpty() && registered.get() == receiver && receiver.callback().test(paths);
        } catch (RuntimeException failure) {
            ctx.logger().error("接收桌宠文件拖放失败", failure);
        } finally {
            event.setDropCompleted(accepted);
            event.consume();
        }
    }

    private Receiver eligible(DragEvent event) {
        Receiver receiver = registered.get();
        return receiver != null && event.getGestureSource() == null && event.getDragboard().hasFiles()
                && event.getDragboard().getTransferModes().contains(TransferMode.COPY) ? receiver : null;
    }

    private void updateHover(Receiver receiver) {
        if (hovering == receiver) {
            return;
        }
        cancel();
        if (receiver != null) {
            hovering = receiver;
            entered.accept(receiver.hoverAction());
        }
    }

    private record Receiver(String hoverAction, Predicate<List<Path>> callback) {
    }
}
