package cn.edu.buaa.soft.polypet.plugin.activity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import cn.edu.buaa.soft.polypet.api.service.study.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import cn.edu.buaa.soft.polypet.api.service.study.FocusQueryService.*;

class ActivityTest {
    @Test void hourAndMinuteBinsUseClockBoundaries() {
        var utc = java.time.ZoneOffset.UTC;
        assertEquals(25, ActivityChart.boundaries(0, 86400000, 1, utc).length);
        assertArrayEquals(new long[]{0,60000,90000}, ActivityChart.boundaries(30000,90000,0,utc));
        assertEquals(61, ActivityChart.boundaries(0,3600000,0,utc).length);
        var zone = java.time.ZoneId.of("America/New_York");
        long start = java.time.LocalDate.of(2026,3,8).atStartOfDay(zone).toInstant().toEpochMilli();
        long[] week = ActivityChart.boundaries(start,start+7*86400000L,7,zone);
        assertEquals(23*3600000, week[1]-week[0]);
    }

    @Test void boundariesAndDelayedEvents() {
        var r = new Round("a","", "", 30, 50, true, List.of(new Segment(0,15), new Segment(20,50)));
        var state = new State(Phase.IDLE, null, 0, List.of(r), "", null);
        assertEquals("a", ActivityInput.owner(state, 14));
        assertEquals("", ActivityInput.owner(state, 15));
        assertEquals("a", ActivityInput.owner(state, 20));
        assertEquals("", ActivityInput.owner(state, 50));
        assertEquals(15, ActivityReport.overlap(0,15,0,50));
    }

    @Test void pausedCollectionAndNoDoubleCounting() {
        var store = new ActivityCore();
        store.connect(true);
        long t = System.currentTimeMillis();
        for (int i=0;i<2700;i++) store.tap(t,true, i<2500 ? "a" : "");
        store.pause(true);
        store.tap(t,false,"");
        var data = store.read(0,Long.MAX_VALUE);
        assertEquals(2700, data.buckets().stream().mapToLong(b -> b.keyboard()).sum());
        assertEquals(2500, data.buckets().stream().filter(b -> b.session().equals("a")).findFirst().orElseThrow().keyboard());
        assertEquals(0, data.buckets().stream().mapToLong(b -> b.mouse()).sum());
    }

    @Test void noFocusServiceStillSupportsDailyReport() {
        var date = java.time.LocalDate.now();
        var zone = java.time.ZoneId.systemDefault();
        var activity = new ActivityCore();
        assertEquals("", ActivityInput.owner((FocusQueryService) null, 100));
        var day = new ActivityReport.Page(date, 1, null, null);
        var report = ActivityReport.query(day, zone, activity, null).orElseThrow();
        assertTrue(report.buckets().isEmpty());
        assertFalse(report.data().online());
        assertTrue(report.rounds().isEmpty());
        var missing = new ActivityReport.Page(date, 1, null, "missing");
        assertTrue(ActivityReport.query(missing, zone, activity, null).isEmpty());
    }

    @Test void splitServicesShareStateAndRespectExclusiveEnd() {
        var core = new ActivityCore();
        ActivityQueryService query = core;
        ActivityRecorder recorder = core;
        ActivityControlService control = core;
        recorder.connect(true);
        long now = System.currentTimeMillis();
        long start = now / 60000 * 60000;
        recorder.tap(now, true, "a");
        control.pause(true);
        control.pause(true);
        assertTrue(query.paused());
        recorder.tap(now, true, "a");
        assertTrue(query.read(start, start).buckets().isEmpty());
        assertTrue(query.read(0, start).buckets().isEmpty());
        assertEquals(1, query.read(start, start + 60000).buckets().getFirst().keyboard());
        assertThrows(IllegalArgumentException.class, () -> query.read(2, 1));
        recorder.connect(false);
        control.pause(false);
        assertFalse(query.paused());
        assertFalse(query.read(0, Long.MAX_VALUE).online());
    }

    @Test void snapshotCopiesBothCollections() {
        var buckets = new java.util.ArrayList<ActivityQueryService.Bucket>();
        var ranges = new java.util.ArrayList<ActivityQueryService.Range>();
        var data = new ActivityQueryService.Data(buckets, ranges, false, false, null);
        buckets.add(new ActivityQueryService.Bucket(0, "", 1, 2));
        ranges.add(new ActivityQueryService.Range(1, 2));
        assertTrue(data.buckets().isEmpty());
        assertTrue(data.ranges().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> data.ranges().clear());
        assertThrows(IllegalArgumentException.class, () -> new ActivityQueryService.Range(2, 1));
    }

    @Test void damagedActivityFileIsNotOverwritten(@TempDir Path dir) throws Exception {
        var store = new ActivityStore(dir);
        assertTrue(store.load().isEmpty());
        var data = new ActivityQueryService.Data(List.of(), List.of(), true, false, "");
        store.save(data);
        assertEquals(data, store.load().orElseThrow());
        var file = Files.writeString(dir.resolve("activity.json"), "{");
        assertThrows(java.io.IOException.class, store::load);
        assertEquals("{", Files.readString(file));
    }
}
