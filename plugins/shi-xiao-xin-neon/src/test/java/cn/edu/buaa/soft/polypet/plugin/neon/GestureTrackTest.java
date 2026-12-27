package cn.edu.buaa.soft.polypet.plugin.neon;

import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import javafx.geometry.Bounds;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GestureTrackTest {
    private final Map<String, Animation> clips = new HashMap<>();
    private GestureTrack track;

    @BeforeEach void setup() throws Exception {
        var pack = NeonPack.load();
        for (String id : pack.actions()) clips.put(id, pack.animation(id).orElseThrow());
        track = new GestureTrack(clips);
    }

    @Test void hoveringHoldsTheOpenBeakAndGulpStartsWithIdenticalPose() {
        assertEquals(0, track.at("mouth-open",0,0).gape());
        double half = track.at("mouth-open",2,115_000_000).gape();
        assertTrue(half > 0 && half < 1);
        var held = track.at("mouth-open",3,8_000_000_000L);
        assertEquals(1,held.gape());
        assertEquals(held.gape(),track.at("swallow",0,8_000_000_000L).gape());
        var nod = track.at("swallow",3,8_250_000_000L);
        assertEquals(0,nod.gape());
        assertEquals(1,nod.shut());
        assertEquals(1,nod.nod());
        var end = track.at("swallow",5,8_450_000_000L);
        assertEquals(0,end.shut()+end.gape()+end.nod());
        assertEquals(1,track.at("swallow",0,8_500_000_000L).gape());
    }

    @Test void skippedFramesRestartAndInterruption() {
        assertSame(Gesture.Sample.REST,track.at("idle",0,0));
        assertEquals(.5,track.at("waving",4,100).phase());
        assertEquals(0,track.at("waving",0,200).phase());
        assertTrue(track.at("waving",0,80_000_200).phase() > 0);
        assertSame(Gesture.Sample.REST,track.at("tap-ready",0,90_000_200));
        assertEquals(0,track.at("waving",0,91_000_200).phase());
        assertSame(Gesture.Sample.REST,track.at("jumping",99,100_000_200));
        assertSame(Gesture.Sample.REST,new GestureTrack(Map.of()).at("waiting",0,0));
    }

    @Test void jumpHasTakeoffAndLanding() {
        assertTrue(Gesture.JUMP.sample(.13).crouch() > .9);
        assertTrue(Gesture.JUMP.sample(.5).flight() > .9);
        assertTrue(Gesture.JUMP.sample(.83).crouch() > .7);
        assertEquals(0,Gesture.JUMP.sample(1).flight());
    }

    @Test void everyPoseStaysInTheCellAtHighRefreshRates() throws Exception {
        var pack = NeonPack.load();
        try (var renderer = pack.createRenderer()) {
            long now = 0;
            for (var gesture : Gesture.values()) {
                int frame = 0;
                for (var step : clips.get(gesture.id).frames()) {
                    long duration = step.duration().toNanos();
                    for (long elapsed = 0; elapsed < duration; elapsed += 8_333_333) {
                        assertTrue(renderer.render(gesture.id,frame,false,now+elapsed));
                        Bounds b = renderer.node().getBoundsInParent();
                        assertTrue(b.getMinX() >= 0 && b.getMaxX() <= 192
                                && b.getMinY() >= 0 && b.getMaxY() <= 208, () -> gesture+" "+b);
                    }
                    now += duration;
                    frame++;
                }
                assertTrue(renderer.render("idle",0,false,now));
                assertEquals(0,renderer.node().getTranslateY(),1e-8);
            }
        }
    }
}
