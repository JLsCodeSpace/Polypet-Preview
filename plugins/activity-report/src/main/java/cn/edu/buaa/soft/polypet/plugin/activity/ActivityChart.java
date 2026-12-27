package cn.edu.buaa.soft.polypet.plugin.activity;

import cn.edu.buaa.soft.polypet.api.service.study.ActivityQueryService.*;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.Round;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Label;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.LongConsumer;
import static cn.edu.buaa.soft.polypet.plugin.activity.ActivityReport.*;

/** 同一坐标系绘制输入次数、采集覆盖和专注片段。按自然日或整分钟划分列。 */
final class ActivityChart extends Canvas {
    private static final double LEFT = 48, WIDTH = 724;
    private final Label hint;
    private long[] edges;
    private long[] keys, clicks;
    private String[] tips;
    private boolean multi;
    private long peak;
    private int hover = -1;
    private List<Round> rounds;
    private List<Range> ranges;
    private LongConsumer drill;
    private String help;
    private boolean precise;

    ActivityChart(Label hint) {
        super(776, 164);
        this.hint = hint;
        setOnMouseMoved(e -> {
            int next = index(e.getX());
            if (next != hover) { hover = next; draw(); }
        });
        setOnMouseExited(e -> { hover = -1; draw(); });
        setOnMouseClicked(e -> {
            int i = index(e.getX());
            if (i >= 0 && drill != null && e.getButton() == javafx.scene.input.MouseButton.PRIMARY) drill.accept(edges[i]);
        });
    }

    private int index(double x) {
        return edges == null || x < LEFT || x >= WIDTH + LEFT ? -1 : (int)((x-LEFT)/WIDTH*(edges.length-1));
    }

    static long[] boundaries(long from, long to, int days, ZoneId zone) {
        if (days > 1) {
            LocalDate date = Instant.ofEpochMilli(from).atZone(zone).toLocalDate();
            long[] points = new long[days+1];
            for (int i=0; i<=days; i++) points[i] = date.plusDays(i).atStartOfDay(zone).toInstant().toEpochMilli();
            return points;
        }
        long step = days == 1 ? 3600000L : Math.max(1, Math.ceilDiv(to-from, 5400000L))*60000;
        long start = Math.floorDiv(from, step)*step;
        if (days == 1) start = from;
        long[] points = new long[(int)Math.ceilDiv(to-start,step)+1];
        for (int i=0; i<points.length; i++) points[i] = Math.min(to,start+i*step);
        return points;
    }

    void update(long[] points, int days, List<Bucket> buckets, List<Round> tasks,
                List<Range> coverage, LongConsumer navigate) {
        if (edges == null || edges[0] != points[0] || edges.length != points.length) hover = -1;
        edges = points;
        rounds = tasks;
        ranges = coverage;
        multi = days > 1;
        precise = days == 0 && points.length <= 3;
        drill = navigate;
        setCursor(drill == null ? Cursor.DEFAULT : Cursor.HAND);
        int n = edges.length-1;
        if (hover >= n) hover = -1;
        keys = new long[n];
        clicks = new long[n];
        tips = new String[n];
        peak = 1;
        for (var b : buckets) {
            int i = java.util.Arrays.binarySearch(edges, b.minute());
            if (i < 0) i = -i-2;
            if (i < 0 || i >= n) continue;
            keys[i] += b.keyboard();
            clicks[i] += b.mouse();
            peak = Math.max(peak, keys[i]+clicks[i]);
        }
        for (int i=0; i<n; i++) {
            long a = edges[i], b = edges[i+1];
            boolean recorded = ranges.stream().anyMatch(r -> overlap(a,b,r.start(),r.end())>0);
            tips[i] = tick(a) + (multi ? "" : " – " + tick(b)) + "     " +
                    (recorded ? "键盘 " + keys[i] + " 次     鼠标 " + clicks[i] + " 次" : "未采集") +
                    "     专注 " + elapsed(duration(rounds,a,b));
        }
        help = ranges.isEmpty() ? "当前时段没有采集记录" : multi ? "点击日期查看当天活动" : days == 1 ? "点击时段查看每分钟的活动" : "悬停查看时段详情";
        draw();
    }

    private String tick(long t) {
        return Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(multi ? "MM/dd" : precise ? "HH:mm:ss" : "HH:mm"));
    }

    private void draw() {
        if (edges == null) return;
        int n = edges.length-1;
        double width = WIDTH/n, bar = Math.min(32,width*.63);
        var g = getGraphicsContext2D();
        g.clearRect(0,0,getWidth(),getHeight());
        g.setTextAlign(TextAlignment.RIGHT);
        for (int j=0; j<=3; j++) {
            long mark = Math.round(peak*j/3.0);
            double y = 114 - 102.0*mark/peak;
            g.setFill(Color.web("#806959"));
            g.fillText(String.valueOf(mark),LEFT-9,y+4);
            g.setStroke(Color.web("#eee6da"));
            g.strokeLine(LEFT,y,LEFT+WIDTH,y);
        }
        g.setTextAlign(TextAlignment.CENTER);
        for (int i=0; i<n; i++) {
            double x = LEFT+i*width, center = x+width/2;
            long a = edges[i], b = edges[i+1];
            if (i==hover) {
                g.setFill(Color.web("#a85e2b19"));
                g.fillRoundRect(x,4,width,132,5,5);
            }
            double k = 102.0*keys[i]/peak, m = 102.0*clicks[i]/peak;
            g.setFill(Color.web("#d98848"));
            g.fillRect(center-bar/2,114-k,bar,k);
            g.setFill(Color.web("#855036"));
            g.fillRect(center-bar/2,114-k-m,bar,m);
            g.setFill(Color.web("#e8e1d6"));
            g.fillRect(x,120,width,4);
            for (var r : ranges) {
                long length = overlap(a,b,r.start(),r.end());
                if (length > 0) {
                    g.setFill(Color.web("#c7945f"));
                    g.fillRect(x+width*Math.max(0,r.start()-a)/(b-a),120,Math.max(1,width*length/(b-a)),4);
                }
            }
            for (var r : rounds) for (var s : r.segments()) {
                long length = overlap(a,b,s.start(),s.end());
                if (length > 0) {
                    g.setFill(Color.web("#558865"));
                    g.fillRect(x+width*Math.max(0,s.start()-a)/(b-a),128,Math.max(2,width*length/(b-a)),5);
                }
            }
            if (i % Math.max(1,Math.ceilDiv(n,12)) == 0) {
                g.setFill(Color.web("#806959"));
                g.fillText(tick(a),Math.min(LEFT+WIDTH-18,center),154);
            }
        }
        hint.setText(hover>=0 ? tips[hover] : help);
    }
}
