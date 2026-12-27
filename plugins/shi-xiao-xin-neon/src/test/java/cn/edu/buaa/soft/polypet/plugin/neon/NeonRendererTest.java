package cn.edu.buaa.soft.polypet.plugin.neon;

import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.shape.Ellipse;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NeonRendererTest {
    private List<Ellipse> rings(NeonRenderer renderer) {
        var body = (Group) ((Group) renderer.node()).getChildren().getLast();
        return body.getChildren().stream().filter(Ellipse.class::isInstance).map(Ellipse.class::cast).toList();
    }

    @Test void rapidTapsProduceThreeDistinctAlternatingImpacts() {
        for (int interval : new int[]{0, 100, 160, 300}) {
            var renderer = new NeonRenderer(Map.of());
            var rings = rings(renderer);
            var hits = new ArrayList<Integer>();
            double[] opacity = new double[2];
            int previous = -1000;
            for (int ms=0; ms<=1200; ms+=5) {
                long now = ms*1_000_000L;
                if (ms==0) renderer.tap("tap-left",now);
                if (ms==interval) renderer.tap("tap-right",now);
                if (ms==2*interval) renderer.tap("tap-left",now);
                renderer.render("tap-ready",0,false,now);
                for (int i=0; i<2; i++) {
                    var ring = rings.get(i);
                    double value = ring.isVisible() ? ring.getOpacity() : 0;
                    if (value > opacity[i]) {
                        hits.add(i);
                        assertTrue(ms-previous>=75,"落点过近");
                        previous=ms;
                    }
                    opacity[i]=value;
                }
            }
            assertEquals(List.of(0,1,0),hits,"按键间隔 "+interval);
        }
    }

    @Test void interruptionClearsQueueAndBurstsCannotReplayIndefinitely() throws Exception {
        var pack = NeonPack.load();
        var renderer = new NeonRenderer(Map.of("waving",pack.animation("waving").orElseThrow()));
        for (int i=0; i<100; i++) renderer.tap(i%2==0 ? "tap-left" : "tap-right",0);
        renderer.render("tap-ready",0,false,800_000_000L);
        assertTrue(rings(renderer).stream().noneMatch(Ellipse::isVisible));
        renderer.tap("tap-left",900_000_000L);
        renderer.tap("tap-right",905_000_000L);
        renderer.render("waving",0,false,920_000_000L);
        renderer.render("idle",0,false,1_130_000_000L);
        assertTrue(rings(renderer).stream().noneMatch(Ellipse::isVisible));
    }

    @Test void invalidWindowPositionCannotPoisonGaze() {
        var renderer = new NeonRenderer(Map.of());
        renderer.track(new Point2D(Double.NaN, Double.NaN), 0);
        renderer.track(null, .01);
        renderer.track(new Point2D(250, 200), .02);
        renderer.render("idle", 0, false, 0);
        var pupils = renderer.node().lookupAll("Ellipse").stream()
                .filter(n -> n instanceof Ellipse e && e.getRadiusY() == 9.5).toList();
        assertEquals(2, pupils.size());
        for (var eye : pupils) {
            assertTrue(eye.getParent().getTranslateX() > 0);
            assertTrue(eye.getParent().getTranslateY() > 0);
        }
    }

    @Test void liveActionsAndOriginalFramesCoexist() throws Exception {
        var pack = NeonPack.load();
        assertEquals(12, pack.actions().size());
        try (var first = pack.createRenderer(); var second = pack.createRenderer()) {
            assertNotSame(first.node(), second.node());
            for (var name : pack.actions()) {
                assertTrue(pack.animation(name).isPresent());
                assertTrue(first.render(name, 0, false, 0), name);
            }
            assertFalse(first.render("unknown", 0, false, 0));
            assertFalse(first.render("waving", -1, false, 0));
            assertFalse(first.render("swallow", 6, false, 0));
            assertTrue(first.render("idle", 0, true, Long.MAX_VALUE));
        }
    }

    @Test void quickReleaseStillReachesImpactAndReturnsToIdle() {
        var renderer = new NeonRenderer(Map.of());
        long start = -50_000_000_000L;
        renderer.render("idle", 0, false, start);
        renderer.tap("tap-left", start);
        for (int i=1; i<=24; i++) renderer.render("tap-ready", 0, false, start+i*10_000_000L);
        var body = (Group) ((Group) renderer.node()).getChildren().getLast();
        var ring = body.getChildren().stream().filter(Ellipse.class::isInstance).findFirst().orElseThrow();
        assertTrue(ring.isVisible());
        for (int i=25; i<=80; i++) renderer.render("idle", 0, false, start+i*10_000_000L);
        assertFalse(ring.isVisible());
        assertTrue(renderer.node().getBoundsInLocal().getMaxY() <= 208);
    }
}
