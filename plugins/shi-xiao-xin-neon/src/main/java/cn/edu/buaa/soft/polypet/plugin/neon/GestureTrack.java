package cn.edu.buaa.soft.polypet.plugin.neon;

import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import java.util.HashMap;
import java.util.Map;

/** 将离散帧号与宿主时钟合成连续进度。跳帧时由当前格子的边界校准。 */
final class GestureTrack {
    private record Clip(Gesture gesture, long[] edges) {}
    private final Map<String,Clip> clips = new HashMap<>();
    private Clip playing;
    private int previousFrame;
    private long start;

    GestureTrack(Map<String,Animation> animations) {
        for (Gesture g : Gesture.values()) {
            var animation = animations.get(g.id);
            if (animation == null) continue;
            long[] edges = new long[animation.frames().size()+1];
            for (int i=1; i<edges.length; i++) {
                edges[i] = Math.addExact(edges[i-1], animation.frames().get(i-1).duration().toNanos());
            }
            clips.put(g.id, new Clip(g,edges));
        }
    }

    Gesture.Sample at(String action, int frame, long now) {
        Clip clip = clips.get(action);
        if (clip == null || frame < 0 || frame >= clip.edges.length-1) {
            playing = null;
            return Gesture.Sample.REST;
        }
        var edges = clip.edges;
        if (playing != clip || frame < previousFrame) {
            start = now - edges[frame];
            playing = clip;
        }
        previousFrame = frame;
        long elapsed = Math.clamp(now-start,edges[frame],edges[frame+1]);
        return clip.gesture.sample((double) elapsed / edges[edges.length-1]);
    }
}
