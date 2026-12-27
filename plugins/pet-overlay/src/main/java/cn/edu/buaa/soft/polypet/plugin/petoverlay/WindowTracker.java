package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.ListChangeListener;
import javafx.stage.Stage;
import javafx.stage.Screen;
import javafx.stage.Window;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** 只订阅本进程的 Stage 和显式登记的窗口。自动 Popup 不参与避让。 */
final class WindowTracker {
    private final Map<Window,Integer> extra = new IdentityHashMap<>();
    private final Set<Window> watched = Collections.newSetFromMap(new IdentityHashMap<>());
    private final ChangeListener<Object> changed;
    private final Runnable request;
    private final Consumer<Throwable> failure;
    private final boolean windowsPlatform = System.getProperty("os.name", "").startsWith("Windows");
    private volatile List<Occlusion.Layer> layers = List.of();
    private volatile boolean sampling, unavailable;
    private ScheduledExecutorService worker;
    private WindowsLayers source;
    private final ListChangeListener<Window> windows = c -> {
        while (c.next()) {
            for (Window w : c.getRemoved()) if (!extra.containsKey(w)) unwatch(w);
            for (Window w : c.getAddedSubList()) if (w instanceof Stage) watch(w);
        }
    };

    WindowTracker(Runnable request) {
        this(request, ignored -> {});
    }

    WindowTracker(Runnable request, Consumer<Throwable> failure) {
        this.request = request;
        this.failure = failure;
        changed = (property, previous, current) -> request.run();
    }

    void start() {
        Window.getWindows().addListener(windows);
        for (Window w : Window.getWindows()) if (w instanceof Stage) watch(w);
    }

    void register(Window w) {
        extra.merge(w,1,Integer::sum);
        watch(w);
    }

    void withdraw(Window w) {
        extra.computeIfPresent(w,(k,n)-> n > 1 ? n-1 : null);
        if (!extra.containsKey(w) && (!(w instanceof Stage) || !w.isShowing())) unwatch(w);
    }

    private List<ObservableValue<?>> sources(Window w) {
        List<ObservableValue<?>> result = new ArrayList<>(List.of(w.xProperty(),w.yProperty(),w.widthProperty(),
                w.heightProperty(),w.showingProperty(),w.opacityProperty(),w.sceneProperty(),
                w.outputScaleXProperty(),w.outputScaleYProperty()));
        if (w instanceof Stage s) result.add(s.iconifiedProperty());
        return result;
    }

    private void watch(Window w) {
        if (!watched.add(w)) return;
        sources(w).forEach(o->o.addListener(changed));
        request.run();
    }

    private void unwatch(Window w) {
        if (!watched.remove(w)) return;
        sources(w).forEach(o->o.removeListener(changed));
        request.run();
    }

    static Rect bounds(Window w) {
        if (w == null || w.getScene()==null || !w.isShowing() || w.getOpacity() <= 0
                || (w instanceof Stage s && s.isIconified())) return null;
        if (!Rect.valid(w.getX(),w.getY(),w.getWidth(),w.getHeight())) return null;
        return new Rect(w.getX(),w.getY(),w.getWidth(),w.getHeight());
    }

    List<Rect> reserved(Window owner, boolean needed) {
        var result = new ArrayList<Rect>();
        var snapshot = layers;
        boolean neededSample = false;
        for (Window w : watched) {
            if (w == owner) continue;
            var r = bounds(w);
            if (r == null) continue;
            if (needed && windowsPlatform && w instanceof Stage) {
                neededSample = true;
                result.addAll(Occlusion.visible(r, physical(w, r), snapshot));
            } else result.add(r);
        }
        sampling = neededSample;
        if (!sampling) layers = List.of();
        if (sampling && worker == null && !unavailable) {
            worker = Executors.newSingleThreadScheduledExecutor(
                    Thread.ofPlatform().daemon().name("polypet-occlusion").factory());
            worker.scheduleWithFixedDelay(this::sample, 0, 180, TimeUnit.MILLISECONDS);
        }
        return List.copyOf(result);
    }

    private static Rect physical(Window window, Rect r) {
        double sx = window.getOutputScaleX(), sy = window.getOutputScaleY();
        var screens = Screen.getScreensForRectangle(r.cx(), r.cy(), 1, 1);
        var origin = (screens.isEmpty() ? Screen.getPrimary() : screens.getFirst()).getBounds();
        double x = origin.getMinX(), y = origin.getMinY();
        return new Rect(x+(r.x()-x)*sx, y+(r.y()-y)*sy, r.width()*sx, r.height()*sy);
    }

    private void sample() {
        if (!sampling || unavailable) return;
        try {
            if (source == null) source = new WindowsLayers();
            var next = source.snapshot();
            if (sampling && !next.equals(layers)) {
                layers = next;
                request.run();
            }
        } catch (RuntimeException | LinkageError ex) {
            unavailable = true;
            layers = List.of();
            failure.accept(ex);
            request.run();
        }
    }

    int size() { return watched.size(); }

    void close() {
        sampling = false;
        if (worker != null) worker.shutdownNow();
        layers = List.of();
        Window.getWindows().removeListener(windows);
        List.copyOf(watched).forEach(this::unwatch);
        extra.clear();
    }
}
