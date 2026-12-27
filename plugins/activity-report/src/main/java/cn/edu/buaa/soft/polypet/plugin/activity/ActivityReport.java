package cn.edu.buaa.soft.polypet.plugin.activity;

import cn.edu.buaa.soft.polypet.api.service.study.ActivityQueryService;
import cn.edu.buaa.soft.polypet.api.service.study.ActivityQueryService.*;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.*;
import java.time.*;
import java.util.*;

/** 在同一时间窗口内筛选任务、输入和有效覆盖，结果供表格和图表共用。 */
record ActivityReport(long from, long to, int days, Round detail, List<Round> rounds,
                      Data data, List<Bucket> buckets, long recorded) {
    record Page(LocalDate date, int days, Long hour, String id) {}

    static Optional<ActivityReport> query(Page page, ZoneId zone, ActivityQueryService activity,
                                          FocusQueryService focus) {
        List<Round> all = new ArrayList<>();
        if (focus != null) {
            State s = focus.snapshot();
            all.addAll(s.history());
            if (s.phase()==Phase.FOCUSING || s.phase()==Phase.PAUSED) all.add(s.current());
        }
        Round detail = all.stream().filter(r -> r.id().equals(page.id())).findFirst().orElse(null);
        if (page.id() != null && detail == null) return Optional.empty();
        long a = midnight(page.date().minusDays(page.days()-1L), zone), b = midnight(page.date().plusDays(1), zone);
        int days = page.days();
        if (detail != null) {
            a = detail.segments().getFirst().start();
            b = Math.max(a+1,detail.end()==0 ? System.currentTimeMillis() : detail.end());
            days = 0;
        } else if (page.hour() != null) {
            a = page.hour();
            b = a+3600000;
            days = 0;
        }
        final long from = a, to = b;
        List<Round> rounds = detail == null ? all.reversed().stream().filter(r -> duration(List.of(r),from,to)>0).toList() : List.of(detail);
        Data data = activity.read(from/60000*60000,to);
        var buckets = data.buckets().stream().filter(t -> detail==null || detail.id().equals(t.session())).toList();
        var ranges = data.ranges().stream().filter(r -> overlap(r.start(),r.end(),from,to)>0).toList();
        long recorded = ranges.stream().mapToLong(r -> detail==null ? overlap(from,to,r.start(),r.end()) : duration(rounds,r.start(),r.end())).sum();
        return Optional.of(new ActivityReport(from, to, days, detail, rounds, data, buckets, recorded));
    }

    private static long midnight(LocalDate date, ZoneId zone) {
        return date.atStartOfDay(zone).toInstant().toEpochMilli();
    }

    static long overlap(long a,long b,long c,long d) { return Math.max(0, Math.min(b,d)-Math.max(a,c)); }
    static long duration(List<Round> tasks,long a,long b) {
        return tasks.stream().flatMap(r -> r.segments().stream()).mapToLong(s -> overlap(a,b,s.start(),s.end())).sum();
    }
    static String elapsed(long ms) {
        long min = ms/60000;
        return min>=60 ? min/60+"时 "+min%60+"分" : min+"分 "+ms/1000%60+"秒";
    }
}
