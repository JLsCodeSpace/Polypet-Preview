package cn.edu.buaa.soft.polypet.plugin.focus;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.overlay.OverlayStatus;
import cn.edu.buaa.soft.polypet.api.service.study.*;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.*;
import cn.edu.buaa.soft.polypet.api.service.study.FocusControlService.Command;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.scene.shape.*;
import javafx.stage.Stage;
import java.io.IOException;
import java.time.*;
import java.util.ArrayList;
import java.util.Base64;

/** 专注窗口只展示核心快照。收起窗口和重建状态条 都不重置计时。 */
public final class FocusPet implements Plugin<Void> {
    private Context ctx;
    private FocusQueryService focus;
    private FocusControlService control;
    private Pet pet;
    private ReportViewService reports;
    private Stage stage;
    private VBox root;
    private Label clock, goal, notice, subtitle;
    private ProgressBar progress;
    private Runnable publish;
    private final Runnable openPanel = () -> ctx.ui(this::open);
    private FocusOverlayPlugin.Frame frame = new FocusOverlayPlugin.Frame(null);
    private Arc arc;
    private FocusForm form;
    private boolean settings, confirming;
    private Phase displayed;

    /** 供内核反射创建，挂载后在界面线程初始化控件。 */
    public FocusPet() {}

    /** 注册窗口、菜单和计时提示，缺少样式时抛出 IOException 中止挂载。 */
    @Override
    public void apply(Context context, Void config) throws IOException {
        ctx = context;
        focus = ctx.get(FocusQueryService.KEY);
        control = ctx.get(FocusControlService.KEY);
        pet = ctx.get(Pet.KEY);
        reports = ctx.find(ReportViewService.KEY).orElse(null);
        String css;
        try (var in = getClass().getResourceAsStream("/study.css")) {
            if (in == null) throw new IOException("缺少专注样式");
            css = "data:text/css;base64," + Base64.getEncoder().encodeToString(in.readAllBytes());
        }
        ctx.effect(() -> () -> ctx.ui(() -> { if (stage != null) stage.close(); }));
        publish = FocusOverlayPlugin.CHANNEL.publish(ctx, () -> frame);
        ctx.ui(() -> setup(css));
        ctx.on(FocusQueryService.CHANGED, s -> ctx.ui(() -> changed(s)));
        ctx.setInterval(Duration.ofSeconds(1), () -> ctx.ui(this::refresh));
    }

    private void setup(String css) {
        stage = new Stage();
        stage.setTitle("专注陪伴");
        stage.setResizable(false);
        root = new VBox();
        root.getStyleClass().add("study");
        root.getStylesheets().add(css);
        root.setPrefWidth(444);
        form = new FocusForm(this, focus, control);
        WindowFrame.install(stage, new Scene(root));
        stage.getScene().setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) ctx.ui(() -> {
                if (confirming || settings) home();
                else stage.hide();
            });
        });
        ctx.track(pet.menu().add(new MenuItem("陪我专注", 30, () -> ctx.ui(this::open))));
        refresh();
    }

    private void changed(State s) {
        if (stage == null) return;
        String action = switch (s.phase()) {
            case COMPLETED -> s.current().complete() ? "jumping" : null;
            case FOCUSING -> s.current().segments().size() == 1 ? "waving" : null;
            case PAUSED -> "waiting";
            default -> null;
        };
        if (action != null) {
            try { pet.play(action); }
            catch (IllegalArgumentException ignored) { /* 角色包可能不含可选动作。 */ }
        }
        if (stage.isShowing() && displayed != s.phase()) home();
        if (s.phase() == Phase.COMPLETED || s.phase() == Phase.REST_COMPLETED) {
            if (!stage.isShowing() && (!s.preferences().hud() || !pet.isShown())) open();
        }
        refresh();
    }

    private void home() {
        confirming = settings = false;
        build();
    }

    private void open() {
        if (!stage.isShowing()) home();
        stage.setIconified(false);
        stage.show();
        stage.toFront();
    }

    private void build() {
        State s = focus.snapshot();
        displayed = s.phase();
        clock = subtitle = null;
        arc = null;
        var actions = new ArrayList<Node>();
        if (!settings && reports != null) actions.add(button("活动日报", () -> reports.open(null), "link"));
        if (!settings && displayed == Phase.IDLE) actions.add(button("设置", () -> {
            settings = true;
            build();
        }, "link"));
        var header = WindowHeader.window(settings ? "专注设置" : "专注陪伴",
                "M12 3 A9 9 0 1 1 11.99 3 M12 7 V12 L16 14", actions.toArray(Node[]::new));
        Node body = settings ? form.settings(this::home) : displayed == Phase.IDLE ? form.form() : session(s);
        goal = label("", "muted");
        progress = new ProgressBar();
        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setPrefHeight(6);
        notice = label("", "error");
        var details = new VBox(14, body);
        details.getStyleClass().add("study-body");
        if (!settings) details.getChildren().add(new VBox(7, goal, progress));
        details.getChildren().add(notice);
        root.getChildren().setAll(header, details);
        refresh();
        stage.sizeToScene();
    }

    private Node session(State state) {
        Round r = state.current();
        boolean running = displayed == Phase.FOCUSING || displayed == Phase.PAUSED;
        boolean rest = displayed == Phase.RESTING;
        Label task = label(r.name(), "section");
        task.setMaxWidth(320);
        task.setTooltip(new Tooltip(r.name()));
        var info = row(8, label(r.category(), "chip"), task);
        info.getStyleClass().remove("row");
        info.setAlignment(Pos.CENTER);
        clock = label("", "timer");
        subtitle = label("", "muted");
        Circle track = new Circle(94);
        track.getStyleClass().add("timer-ring");
        arc = new Arc(0,0,94,94,90,-360);
        arc.setManaged(false);
        arc.setCenterX(100);
        arc.setCenterY(100);
        arc.getStyleClass().add("timer-fill");
        style(arc, "rest", rest || displayed == Phase.REST_COMPLETED || displayed == Phase.COMPLETED && r.complete());
        var numbers = new VBox(3, label(status(state), "accent"), clock, subtitle);
        numbers.setAlignment(Pos.CENTER);
        StackPane dial = new StackPane(track, arc, numbers);
        dial.setMinSize(200,200);
        dial.setMaxSize(200,200);
        var card = new VBox(15, info, dial);
        card.getStyleClass().addAll("sheet", "clock-card");
        var footer = row(8);
        if (running && confirming) {
            card.getChildren().add(label("结束后会保存已投入的时间", "muted"));
            footer.getChildren().addAll(button("取消", this::home), button("确认结束", () -> control.command(r.id(), Command.END), "primary"));
        } else if (running) {
            boolean active = displayed == Phase.FOCUSING;
            footer.getChildren().addAll(button("收起", stage::hide, "plain"),
                    button("结束并保存", () -> { confirming = true; build(); }),
                    button(active ? "暂停" : "继续", () -> control.command(r.id(), active ? Command.PAUSE : Command.RESUME), "primary"));
        } else {
            if (reports != null && !rest) card.getChildren().add(button("查看本轮报告", () -> reports.open(r.id()), "link"));
            footer.getChildren().add(button(rest ? "跳过休息" : "返回首页", () -> control.command(r.id(), Command.DISMISS)));
            if (!rest) {
                footer.getChildren().add(button("再来一轮", () -> control.start(r.name(), r.category(), (int)(r.plan()/60000))));
                if (displayed == Phase.COMPLETED) footer.getChildren().add(button("休息 " + state.breakMinutes() + " 分钟",
                        () -> control.command(r.id(), Command.REST), "primary"));
            } else footer.getChildren().add(button("收起", stage::hide, "primary"));
        }
        for (var node : footer.getChildren()) grow((Button)node);
        return new VBox(12, card, footer);
    }

    private static String status(State s) {
        return switch (s.phase()) {
            case FOCUSING -> s.current().plan() == 0 ? "正计时" : "剩余时间";
            case PAUSED -> "已暂停";
            case COMPLETED -> s.current().complete() ? "专注完成" : "本轮已保存";
            case RESTING -> "休息中";
            case REST_COMPLETED -> "休息结束";
            case IDLE -> "";
        };
    }

    private void refresh() {
        if (stage == null) return;
        State s = focus.snapshot();
        Round r = s.current();
        boolean active = s.phase() == Phase.FOCUSING || s.phase() == Phase.PAUSED;
        boolean rest = s.phase() == Phase.RESTING;
        boolean countdown = active && r.plan() > 0;
        long value = active || rest ? s.remaining() : r == null ? 0 : r.duration();
        String time = format(value, countdown || rest);
        double ratio = countdown ? Math.clamp(1.0 - (double)s.remaining()/r.plan(), 0, 1) : -1;
        String text = active || rest ? (rest ? "休息 " : s.phase() == Phase.PAUSED ? "暂停 " : "专注 ") + time : status(s);
        OverlayStatus status = r != null && s.preferences().hud() ? new OverlayStatus(text, ratio, openPanel) : null;
        if (!java.util.Objects.equals(status, frame.status())) {
            frame = new FocusOverlayPlugin.Frame(status);
            publish.run();
        }
        if (notice == null || displayed != s.phase()) return;
        if (clock != null) {
            clock.setText(time);
            subtitle.setText(rest ? "放松一下" : countdown ? "已专注 " + format(r.duration(), false) : "累计专注");
            arc.setLength(-360 * (countdown ? ratio : rest ? (double)value/(s.breakMinutes()*60000L) : 1));
        }
        long start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long total = s.history().stream().mapToLong(t -> today(t, start)).sum() + (active ? today(r,start) : 0);
        int target = s.preferences().goal();
        goal.setText("今日专注    " + total/60000 + (target > 0 ? " / " + target : "") + " 分钟"
                + (target > 0 && total >= target*60000L ? "    已达标" : ""));
        progress.setManaged(target > 0);
        progress.setVisible(target > 0);
        if (target > 0) progress.setProgress(Math.min(1, total / (target*60000.0)));
        style(progress, "done", progress.getProgress() >= 1);
        notice.setText(s.warning());
        notice.setManaged(!s.warning().isEmpty());
        notice.setVisible(notice.isManaged());
    }

    static String format(long ms, boolean roundUp) {
        long seconds = (ms + (roundUp ? 999 : 0))/1000;
        return "%02d:%02d".formatted(seconds/60, seconds%60);
    }

    private long today(Round r, long start) {
        return r.segments().stream().mapToLong(p -> Math.max(0, p.end() - Math.max(p.start(), start))).sum();
    }

    Button button(String text, Runnable action, String... classes) {
        Button b = new Button(text);
        b.getStyleClass().addAll(classes);
        b.setOnAction(e -> ctx.ui(action));
        return b;
    }

    static Label label(String text, String type) {
        var l = new Label(text);
        l.getStyleClass().add(type);
        return l;
    }

    static HBox row(int gap, Node... children) {
        var box = new HBox(gap, children);
        box.getStyleClass().add("row");
        return box;
    }

    static Region spacer() {
        var gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        return gap;
    }

    static void grow(Button b) {
        b.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(b, Priority.ALWAYS);
    }

    static void style(Node node, String name, boolean enable) {
        if (enable && !node.getStyleClass().contains(name)) node.getStyleClass().add(name);
        if (!enable) node.getStyleClass().remove(name);
    }
}
