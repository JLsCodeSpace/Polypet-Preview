package cn.edu.buaa.soft.polypet.plugin.neon;

import cn.edu.buaa.soft.polypet.api.service.character.CharacterRenderer;
import cn.edu.buaa.soft.polypet.api.service.character.Animation;
import java.util.ArrayDeque;
import java.util.Map;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.robot.Robot;

import static cn.edu.buaa.soft.polypet.api.service.character.CharacterPack.*;
import static java.lang.Math.*;

/** 将宿主的时间和姿态转换成部件运动。无需独立窗口、定时器或输入钩子。 */
final class NeonRenderer implements CharacterRenderer {
    private final Penguin bird = new Penguin();
    private final GestureTrack track;
    private Robot pointer;
    private boolean pointerUnavailable;
    private long previous;
    private long origin;
    private boolean clockSet;
    private boolean started;
    private double gazeX, gazeY, blink, ready;
    // 先排定落点，在提腕开始时才更新对应的翅膀，保留上一拍的动作。
    private record Beat(boolean left, double contact) {}
    private final ArrayDeque<Beat> beats = new ArrayDeque<>();
    private Beat lastBeat;
    private String lastAction = IDLE;
    private boolean receivedTap;

    NeonRenderer(Map<String,Animation> animations) {
        track = new GestureTrack(animations);
    }

    @Override public Node node() { return bird.node(); }

    // System.nanoTime 的起点可以为负。换算成实例时间，避免与部件的初始时间冲突。
    private double seconds(long now) {
        if (!clockSet) {
            origin = now;
            clockSet = true;
        }
        return (now-origin)*1e-9;
    }

    @Override public void tap(String action, long now) {
        if (!TAP_LEFT.equals(action) && !TAP_RIGHT.equals(action)) return;
        double t = seconds(now);
        while (!beats.isEmpty() && beats.getFirst().contact < t-.3) beats.removeFirst();
        boolean left = TAP_LEFT.equals(action);
        double contact = t + (ready == 0 && !receivedTap ? .230 : Wing.STROKE);
        if (lastBeat != null) {
            contact = max(contact, lastBeat.contact + (lastBeat.left == left ? .160 : .080));
        }
        receivedTap = true;
        // 键盘自动重复时合并超出半秒的输入，避免长时间补播。
        if (contact-t > .5) return;
        lastBeat = new Beat(left,contact);
        beats.addLast(lastBeat);
    }

    @Override public boolean render(String action, int frame, boolean eyesClosed, long now) {
        double dt = started ? min(.1, max(0, (now-previous)*1e-9)) : 0;
        previous = now;
        started = true;
        boolean striking = TAP_LEFT.equals(action) || TAP_RIGHT.equals(action);
        // 兼容直接调用 Pet.play 的动作。事件已送达时不重复触发。
        if (striking && !receivedTap && !action.equals(lastAction)) tap(action, now);
        var sample = track.at(action,frame,now);
        if (sample != Gesture.Sample.REST && !action.equals(lastAction)) {
            bird.cancelTaps();
            beats.clear();
            lastBeat = null;
        }
        lastAction = action;
        receivedTap = false;
        if (sample == Gesture.Sample.REST && !striking && !TAP_READY.equals(action) && !IDLE.equals(action)) {
            return false;
        }
        // 抬鳍与表情各自计时，保留快速按下再松开的落点。
        ready = striking || TAP_READY.equals(action) ? min(1, ready+dt/.16) : max(0, ready-dt/.32);
        blink = eyesClosed ? min(1, blink+dt/.065) : max(0, blink-dt/.105);
        followPointer(dt);
        double t = seconds(now);
        while (!beats.isEmpty() && beats.getFirst().contact - Wing.STROKE <= t) {
            var beat = beats.removeFirst();
            bird.strike(beat.left,beat.contact);
        }
        bird.pose(t, gazeX, gazeY, smooth(blink), smooth(ready), dt, sample);
        return true;
    }

    private void followPointer(double dt) {
        if (pointerUnavailable || node().getScene() == null) return;
        try {
            if (pointer == null) pointer = new Robot();
            // 转到角色格子的本地坐标，随窗口拖动、缩放和屏幕 DPI 自动换算。
            track(node().screenToLocal(pointer.getMousePosition()), dt);
        } catch (SecurityException | UnsupportedOperationException denied) {
            pointerUnavailable = true;
            gazeX = gazeY = 0;
        }
    }

    // 首次布局前可能出现 NaN。若直接参与插值，瞳孔将在后续所有帧里消失。
    void track(Point2D mouse, double dt) {
        if (mouse == null || !Double.isFinite(mouse.getX()) || !Double.isFinite(mouse.getY())) return;
        double x = mouse.getX()-96, y = mouse.getY()-74;
        double distance = hypot(57.5, hypot(x,y));
        double k = 1-exp(-dt*13);
        gazeX += (6*x/distance-gazeX)*k;
        gazeY += (3.6*y/distance-gazeY)*k;
    }

    private static double smooth(double x) { return x*x*(3-2*x); }
}
