package cn.edu.buaa.soft.polypet.plugin.watcher;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** 单线程串行增删和采样。停止监看只撤销采样，不触碰进程或目标文件。 */
final class LocalMonitor implements AutoCloseable {
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("watcher-local").factory());
    private final LinkedHashMap<String,LocalWatch> active = new LinkedHashMap<>();
    private final LinkedHashMap<String,java.nio.file.Path> folders = new LinkedHashMap<>();
    private final Consumer<TaskManager.Row> publish;
    private final Consumer<Runnable> ui;
    private final Consumer<String> warning;

    LocalMonitor(Consumer<TaskManager.Row> publish, Consumer<Runnable> ui, Consumer<String> warning) {
        this.publish=publish;
        this.ui=ui;
        this.warning=warning;
        worker.scheduleWithFixedDelay(this::tick,1,1,TimeUnit.SECONDS);
    }

    void list(Consumer<java.util.List<ProcessWatch.Choice>> ready) {
        work(() -> {
            try {
                var choices=ProcessWatch.choices();
                ui.accept(() -> ready.accept(choices));
            } catch (RuntimeException denied) {
                ui.accept(() -> ready.accept(java.util.List.of()));
            }
        });
    }

    private void work(Runnable action) {
        try { worker.execute(action); }
        catch (RejectedExecutionException stopped) { /* 插件已卸载 */ }
    }

    void start(LocalWatch task, Consumer<String> result) {
        work(() -> {
            if (active.values().stream().anyMatch(w -> w.key().equals(task.key()))) {
                ui.accept(() -> result.accept("该目标已在监看中"));
                return;
            }
            if (active.size()>=32) {
                ui.accept(() -> result.accept("最多同时监看 32 个本机目标"));
                return;
            }
            String id=task.newId();
            active.put(id,task);
            var first=sample(id,task);
            ui.accept(() -> result.accept(first.state()==TaskManager.State.LOST ? first.detail() : ""));
        });
    }

    void stop(String id) {
        work(() -> {
            var task=active.remove(id);
            if (task!=null) emit(new TaskManager.Row(id,task.name(),"已停止监看",-1,
                    TaskManager.State.STOPPED,System.nanoTime()/1_000_000));
        });
    }

    private void tick() { new LinkedHashMap<>(active).forEach(this::sample); }

    // 只使用选择器创建的目录记录。网络请求不能传递供桌宠打开的路径。
    void reveal(String id,Consumer<String> report) {
        work(() -> {
            var folder=folders.get(id);
            try {
                if (folder==null || !java.nio.file.Files.isDirectory(folder,java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    throw new IOException();
                java.awt.Desktop.getDesktop().open(folder.toFile());
            } catch (IOException | RuntimeException failure) {
                ui.accept(() -> report.accept("目录已失效或无法打开"));
            }
        });
    }

    void clearHistory() { work(folders::clear); }

    private TaskManager.Row sample(String id,LocalWatch task) {
        long now=System.nanoTime()/1_000_000;
        TaskManager.Row next;
        try { next=task.sample(id,now); }
        catch (IOException | RuntimeException ex) {
            warning.accept("采样失败，已停止该项监看（"+ex.getClass().getSimpleName()+"）");
            next=new TaskManager.Row(id,task.name(),"无法读取目标，请检查权限及路径",-1,TaskManager.State.LOST,now);
        }
        if (!next.active()) active.remove(id);
        if (next.state()==TaskManager.State.SUCCESS && task.folder()!=null) {
            folders.put(id,task.folder());
            if (folders.size()>20) folders.pollFirstEntry();
        }
        emit(next);
        return next;
    }

    private void emit(TaskManager.Row row) {
        if (!worker.isShutdown()) ui.accept(() -> publish.accept(row));
    }

    @Override public void close() { worker.shutdownNow(); }
}
