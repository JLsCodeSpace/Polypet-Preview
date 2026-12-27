package cn.edu.buaa.soft.polypet.plugin.activity;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.study.*;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.*;
import cn.edu.buaa.soft.polypet.api.service.study.ActivityQueryService.Bucket;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowFrame;
import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.*;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import java.io.IOException;
import static cn.edu.buaa.soft.polypet.plugin.activity.ActivityReport.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.LongConsumer;

/** 窗口保留导航、键盘焦点和滚动位置。定时刷新只更新数据。 */
public final class ActivityView implements Plugin<Void>, ReportViewService {
    private Context ctx;
    private ReportLoader loader;
    private ActivityControlService control;
    private FocusQueryService focus;
    private Stage stage;
    private String css;
    private final ZoneId zone = ZoneId.systemDefault();
    private Page page;
    private final Deque<Page> back = new ArrayDeque<>();
    private HBox toolbar;
    private VBox rows;
    private ScrollPane list;
    private ActivityChart chart;
    private Label status, coverage, heading, listTitle, summary;
    private Label[] metrics;
    private Button pause;
    private List<String> shown = List.of();
    private final Map<String,Label> times = new HashMap<>();

    /** 供内核反射创建，首次打开报告时才创建窗口。 */
    public ActivityView() {}

    /** 绑定日报入口和可选专注查询。样式无法读取时抛出 IOException。 */
    @Override
    public void apply(Context context, Void config) throws IOException {
        ctx = context;
        var activity = ctx.get(ActivityQueryService.KEY);
        control = ctx.get(ActivityControlService.KEY);
        focus = ctx.find(FocusQueryService.KEY).orElse(null);
        try (var stream = getClass().getResourceAsStream("/study.css")) {
            if (stream == null) throw new IOException("缺少日报样式");
            css = "data:text/css;base64," + Base64.getEncoder().encodeToString(stream.readAllBytes());
        }
        ctx.effect(() -> {
            loader = new ReportLoader(ctx, zone, activity, focus);
            return () -> {
                loader.stop();
                ctx.ui(() -> { if (stage != null) stage.close(); });
            };
        });
        ctx.track(ctx.get(Pet.KEY).menu().add(new MenuItem("活动日报", 31, () -> open(null))));
        ctx.provide(KEY, this);
        ctx.setInterval(Duration.ofSeconds(3), () -> ctx.ui(() -> {
            if (stage != null && stage.isShowing() && !stage.isIconified()) refresh();
        }));
    }

    /** {@inheritDoc} */
    @Override
    public void open(String id) {
        ctx.ui(() -> {
            if (stage == null) setup();
            back.clear();
            if (id != null) back.push(new Page(LocalDate.now(),1,null,null));
            show(new Page(LocalDate.now(),1,null,id));
            stage.setIconified(false);
            stage.show();
            stage.toFront();
        });
    }

    private void setup() {
        stage = new Stage();
        stage.setTitle("活动日报");
        stage.setResizable(false);
        var root = new VBox();
        root.setPrefSize(862, 648);
        root.getStyleClass().add("study");
        root.getStylesheets().add(css);
        WindowFrame.install(stage, new Scene(root));
        stage.getScene().setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) ctx.ui(() -> {
                if (back.isEmpty()) stage.hide(); else show(back.pop());
            });
        });
        status = label("", "chip");
        pause = button("", () -> {
            control.pause(!loader.paused());
            refresh();
        }, "link");
        toolbar = row(8);
        var numbers = row(0);
        numbers.getStyleClass().add("sheet");
        metrics = new Label[4];
        int count = focus == null ? 3 : 4;
        for (int i=0; i<count; i++) {
            metrics[i] = label("", "metric");
            var cell = new VBox(1, label(List.of("键盘敲击 · 次","鼠标点击 · 次","键鼠活跃 · 分钟","专注时长").get(i),"muted"),metrics[i]);
            cell.setPrefWidth(790.0/count);
            cell.getStyleClass().add("metric-cell");
            if (i>0) cell.getStyleClass().add("divide");
            numbers.getChildren().add(cell);
        }
        heading = label("", "section");
        Label hint = label("", "muted");
        coverage = label("", "muted");
        chart = new ActivityChart(hint);
        var graph = new VBox(7, row(14,heading,space(),legend("键盘","#d98848"),legend("鼠标","#855036"),
                legend("已采集","#c7945f"),legend("专注","#558865")),chart,row(8,hint,space(),coverage));
        graph.getStyleClass().add("sheet");
        listTitle = label("", "section");
        summary = label("", "muted");
        var strip = row(10,listTitle,space(),summary);
        strip.getStyleClass().add("table-title");
        rows = new VBox();
        list = new ScrollPane(rows);
        list.setFitToWidth(true);
        list.setPrefHeight(120);
        list.setMinHeight(60);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        var table = new VBox(strip,list);
        table.getStyleClass().addAll("table","sheet");
        VBox.setVgrow(table,Priority.ALWAYS);
        VBox.setVgrow(list,Priority.ALWAYS);
        var header = WindowHeader.window("活动日报", "M2 3 V21 H22 M7 16 V11 M13 16 V4 M19 16 V8", status, pause);
        var body = new VBox(12, toolbar, numbers, graph, table);
        body.getStyleClass().add("study-body");
        VBox.setVgrow(body, Priority.ALWAYS);
        root.getChildren().addAll(header, body);
    }

    private void navigate(Page next) {
        back.push(page);
        show(next);
    }

    private void show(Page next) {
        page = next;
        shown = List.of();
        rows.getChildren().clear();
        list.setVvalue(0);
        chart.setDisable(true);
        toolbar.getChildren().clear();
        var nodes = toolbar.getChildren();
        if (!back.isEmpty()) nodes.add(button(page.id()!=null ? "返回日报" : "返回", () -> {
            if (!back.isEmpty()) show(back.pop());
        }, "link"));
        if (page.id() == null && page.hour() == null) {
            LocalDate date = page.date();
            int days = page.days();
            String range = days == 1 ? date.toString() : date.minusDays(days-1L) + "  –  " + date;
            Button nextDate = button("下一期", () -> {
                LocalDate after = date.plusDays(days);
                show(new Page(after.isAfter(LocalDate.now()) ? LocalDate.now() : after,days,null,null));
            });
            nextDate.setDisable(!date.isBefore(LocalDate.now()));
            if (days == 1) nextDate.setText("下一天");
            nodes.addAll(button(days==1 ? "上一天" : "上一期", () -> show(new Page(date.minusDays(days),days,null,null))),
                    label(range,"section"), nextDate, button("今天", () -> open(null),"link"),space());
            var tabs = row(2);
            tabs.getStyleClass().add("segments");
            for (int n : new int[]{1,7,30}) tabs.getChildren().add(button(n==1 ? "单日" : n+" 天", () -> {
                back.clear();
                show(new Page(date,n,null,null));
            }, n==days ? "selected" : "plain"));
            nodes.add(tabs);
        } else nodes.add(label(page.hour() == null ? "本轮报告" : page.date() + "   " + hour(page.hour()) + " – " + hour(page.hour()+3600000), "section"));
        refresh();
    }

    private void refresh() {
        loader.load(page, result -> {
            if (result.isPresent()) render(result.get()); else open(null);
        }, () -> status.setText("日报读取失败，请重试"));
    }

    private void render(ActivityReport report) {
        var data = report.data();
        var buckets = report.buckets();
        var rounds = report.rounds();
        var detail = report.detail();
        long from = report.from(), to = report.to(), recorded = report.recorded();
        int days = report.days();
        status.setText(!data.warning().isBlank() ? data.warning() : !data.online() ? "输入服务未连接" : data.paused() ? "已暂停采集" : "采集中");
        pause.setText(data.paused() ? "继续采集" : "暂停采集");
        metrics[0].setText(recorded==0 ? "—" : "%,d".formatted(buckets.stream().mapToLong(Bucket::keyboard).sum()));
        metrics[1].setText(recorded==0 ? "—" : "%,d".formatted(buckets.stream().mapToLong(Bucket::mouse).sum()));
        metrics[2].setText(recorded==0 ? "—" : ""+buckets.stream().map(Bucket::minute).distinct().count());
        long total = duration(rounds,from,to);
        if (focus!=null) metrics[3].setText(elapsed(total));
        coverage.setText(recorded==0 ? "未采集" : "已采集 " + elapsed(recorded) + (detail!=null && recorded<total ? " · 部分覆盖" : ""));
        heading.setText(days>1 ? "每日活动" : days==1 ? "全天活动" : "时段活动");
        LongConsumer drill = days==0 ? null : t -> ctx.ui(() -> navigate(new Page(Instant.ofEpochMilli(t).atZone(zone).toLocalDate(),1,page.days()>1 ? null : t,null)));
        chart.setDisable(false);
        chart.update(ActivityChart.boundaries(from,to,days,zone),days,buckets,rounds,data.ranges(),drill);
        updateRows(rounds,detail,from,to);
    }

    private void updateRows(List<Round> rounds, Round detail, long from, long to) {
        listTitle.setText(detail == null ? "专注记录" : detail.name());
        listTitle.setMaxWidth(340);
        listTitle.setTooltip(detail == null ? null : new Tooltip(detail.name()));
        summary.setText(detail == null ? rounds.size()+" 轮" : detail.category()+"    "+hour(from)+" – "+hour(to)
                +"    暂停 "+elapsed(to-from-detail.duration()));
        if (page.days() > 1) {
            var categories = new StringJoiner("    ");
            rounds.stream().map(Round::category).distinct().forEach(c -> categories.add(c+" "+
                    elapsed(duration(rounds.stream().filter(r->r.category().equals(c)).toList(),from,to))));
            summary.setText(categories.toString());
        }
        var ids = rounds.stream().map(r -> r.id()+"/"+r.end()+"/"+r.segments().size()).toList();
        if (rows.getChildren().isEmpty() || !shown.equals(ids)) {
            rows.getChildren().clear();
            times.clear();
            shown = ids;
            if (rounds.isEmpty()) {
                var empty = row(10,space(),label(focus==null ? "专注服务未启用" : "这段时间还没有专注记录", "muted"),space());
                empty.setPrefHeight(88);
                rows.getChildren().add(empty);
            }
            if (detail != null) {
                int i=0;
                for (Segment part : detail.segments()) {
                    Label time = label("", "section");
                    times.put(""+i,time);
                    var line = row(14,label("片段 "+(++i),"chip"),label(hour(part.start()),"muted"),space(),time);
                    line.getStyleClass().add("segment-row");
                    rows.getChildren().add(line);
                }
            } else for (Round r : rounds) {
                var name = label(r.name(),"section");
                name.setMaxWidth(330);
                var time = label("", "section");
                times.put(r.id(),time);
                long begin = r.segments().getFirst().start();
                String when = (page.days()>1 || begin<from ? Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()+"   " : "")+hour(begin);
                var line = row(14,label(when,"muted"),label(r.category(),"chip"),name,space(),
                        label(r.end()==0 ? "进行中" : r.complete() ? "已完成" : "提前结束","muted"),time,label("›","accent"));
                line.prefWidthProperty().bind(rows.widthProperty().subtract(32));
                Button entry = button("", () -> navigate(new Page(page.date(),1,null,r.id())), "record");
                entry.setMaxWidth(Double.MAX_VALUE);
                entry.setGraphic(line);
                entry.setTooltip(new Tooltip(r.name()));
                entry.setAccessibleText(r.name()+"，查看详情");
                rows.getChildren().add(entry);
            }
        }
        if (detail == null) for (Round r : rounds) times.get(r.id()).setText(elapsed(duration(List.of(r),from,to)));
        else for (int i=0; i<detail.segments().size(); i++) {
            Segment s = detail.segments().get(i);
            times.get(""+i).setText(elapsed(s.end()-s.start()));
        }
    }

    private String hour(long t) {
        return Instant.ofEpochMilli(t).atZone(zone).format(DateTimeFormatter.ofPattern(page.id() == null ? "HH:mm" : "HH:mm:ss"));
    }
    private Button button(String text,Runnable action,String... styles) {
        Button b = new Button(text);
        b.getStyleClass().addAll(styles);
        b.setOnAction(e -> ctx.ui(action));
        return b;
    }
    private Label label(String text,String type) {
        var l = new Label(text);
        l.getStyleClass().add(type);
        return l;
    }
    private Label legend(String text,String color) {
        var l = label(text,"legend");
        l.setGraphic(new Circle(4,Color.web(color)));
        return l;
    }
    private HBox row(int gap,Node... children) {
        var box = new HBox(gap,children);
        box.getStyleClass().add("row");
        return box;
    }
    private Region space() {
        var region = new Region();
        HBox.setHgrow(region,Priority.ALWAYS);
        return region;
    }
}
