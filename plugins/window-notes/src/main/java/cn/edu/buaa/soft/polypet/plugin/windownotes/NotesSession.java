package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import javafx.scene.image.Image;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** 组织一次启用期间的界面、窗口源和存储。除启停及后台任务外，状态仅在 JavaFX 线程访问。 */
final class NotesSession {
    private final Context ctx;
    private final ReminderEngine engine = new ReminderEngine();
    private final WindowMonitor monitor;
    private final NoteStore store;
    private final ExecutorService files = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("polypet-window-notes-files").factory());

    private Runnable publish;
    private java.util.List<Note> lastPages = java.util.List.of();
    private NoteEditor editor;
    private NoteManager manager;
    private String css;
    private boolean loaded;
    private boolean loading;
    private boolean writing;
    private String warning = "";

    NotesSession(Context ctx) {
        this.ctx = ctx;
        store = new NoteStore(ctx::dataDir, ctx.logger()::warn);
        monitor = new WindowMonitor(ctx, WindowsForegroundSource::new);
    }

    void start() {
        publish = NotesOverlayPlugin.CHANNEL.publish(ctx, () ->
                new NotesOverlayPlugin.Frame(engine.visible(), () -> new NoteCard(this), warning));
        ctx.ui(this::load);
        monitor.start(this::observe);
    }

    void stop() {
        monitor.stop();
        store.close();
        files.shutdownNow();
        ctx.ui(() -> {
            if (editor != null) {
                editor.close();
            }
            if (manager != null) {
                manager.close();
            }
        });
    }

    void ui(Runnable action) {
        ctx.ui(action);
    }

    String css() {
        return css;
    }

    void load() {
        if (loading || loaded) {
            return;
        }
        loading = true;
        warning = "正在读取便签…";
        refresh();
        submit(() -> {
            var styles = NoteStyle.load(ctx.logger());
            ctx.ui(() -> css = styles);
            var notes = store.load();
            ctx.ui(() -> {
                engine.load(notes);
                loading = false;
                loaded = true;
                warning = "";
                refresh();
            });
        }, "读取便签失败", () -> {
            loading = false;
            warning = "清单无法读取。请检查目录权限或恢复 notes.json 后重试，原文件已保留。";
            refresh();
        });
    }

    void compose() {
        edit(null);
    }

    void edit(Note original) {
        if (!loaded) {
            manage();
            return;
        }
        if (editor == null) {
            editor = new NoteEditor(this, original, () -> editor = null);
        }
        editor.show();
    }

    void manage() {
        if (manager == null) {
            manager = new NoteManager(this, () -> manager = null);
        }
        refresh();
        manager.show();
    }

    void choices(Consumer<WindowMonitor.Choices> accept) {
        monitor.choices(accept);
    }

    void preview(UUID id, Consumer<Image> accept) {
        submit(() -> {
            Image image = store.preview(id);
            ctx.ui(() -> accept.accept(image));
        }, "无法读取便签截图", () -> accept.accept(null));
    }

    void save(Note note, Image image, Consumer<String> result) {
        if (writing || !loaded) {
            result.accept("正在处理其他修改，请稍后重试");
            return;
        }
        writing = true;
        refresh();
        var id = note.binding().instance();
        if (id == null) {
            write(note, image, result);
        } else {
            monitor.validate(id, valid -> {
                if (valid) {
                    write(note, image, result);
                } else {
                    writing = false;
                    refresh();
                    result.accept("窗口已关闭或无法确认，请刷新后重新选择");
                }
            });
        }
    }

    private void write(Note note, Image image, Consumer<String> result) {
        submit(() -> {
            store.put(note, image);
            ctx.ui(() -> {
                engine.saved(note);
                writing = false;
                refresh();
                result.accept("");
            });
        }, "保存便签失败", () -> {
            writing = false;
            refresh();
            result.accept("保存失败，请检查磁盘空间、写入权限和截图大小后重试");
        });
    }

    void toggle(Note note) {
        if (editor != null) {
            editor.show();
            return;
        }
        var next = note.status() == Note.Status.ACTIVE ? Note.Status.PAUSED : Note.Status.ACTIVE;
        save(note.withStatus(next), null, this::notice);
    }

    void remove(Note note) {
        if (writing || !loaded || editor != null) {
            notice("请先完成当前编辑");
            return;
        }
        writing = true;
        refresh();
        submit(() -> {
            store.remove(note.id());
            ctx.ui(() -> {
                engine.remove(note.id());
                writing = false;
                refresh();
            });
        }, "删除便签失败", () -> {
            writing = false;
            refresh();
            notice("删除失败，便签已保留。请检查目录权限后重试");
        });
    }

    void dismiss() {
        engine.dismiss();
        publishPages();
    }

    Disposable confirm(Note note, java.util.function.BooleanSupplier current) {
        return ctx.effect(() -> monitor.confirm(note, () -> {
            if (current.getAsBoolean() && engine.visible().contains(note)) displayed(note.id());
        }));
    }

    private void displayed(UUID id) {
        Note completed = engine.displayed(id);
        if (completed != null) {
            refresh();
            submit(() -> store.complete(completed), "保存单次提醒状态失败", () -> {
                warning = "单次提醒状态未保存，重新启动后可能再次出现。";
                publish.run();
                refresh();
            });
        }
    }

    private void notice(String text) {
        if (manager != null) {
            manager.notice(text);
        }
    }

    private void observe(ForegroundWindowSource.Sample sample, Set<WindowSnapshot.Identity> closed) {
        boolean expired = !closed.isEmpty() && engine.expire(closed);
        engine.observe(sample);
        if (expired) {
            refresh();
        } else if (loaded) {
            publishPages();
        }
    }

    private void refresh() {
        monitor.watch(engine.instances());
        if (manager != null) {
            manager.render(engine.all(), loaded, loading, writing, warning);
        }
        if (loaded) publishPages();
    }

    private void publishPages() {
        var pages = engine.visible();
        if (!pages.equals(lastPages)) {
            lastPages = pages;
            publish.run();
        }
    }

    private void submit(Job task, String action, Runnable failed) {
        try {
            files.execute(() -> {
                try {
                    task.run();
                } catch (IOException | RuntimeException failure) {
                    if (!files.isShutdown()) {
                        // 原始异常可能包含标题、路径或 JSON 片段。
                        ctx.logger().error(action, null);
                        ctx.ui(failed);
                    }
                }
            });
        } catch (RejectedExecutionException stopped) {
            // 停用中不再将结果交给界面。
        }
    }

    @FunctionalInterface
    private interface Job {
        void run() throws IOException;
    }
}
