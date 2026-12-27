package cn.edu.buaa.soft.polypet.plugin.neon;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import javafx.scene.transform.Scale;
import javafx.scene.transform.Rotate;

import static cn.edu.buaa.soft.polypet.plugin.neon.Gesture.*;

import static java.lang.Math.*;

/** 矢量部件组合。坐标与原角色包的 192 × 208 格子一致，缩放由宿主负责。 */
final class Penguin {
    private static final String INK = "#080f1c", BLUE = "#064995", GRAY = "#686971";

    private static SVGPath path(String fill, double width, String d) {
        var p = new SVGPath();
        p.setContent(d);
        p.setFill(fill == null ? null : Color.web(fill));
        if (width > 0) {
            p.setStroke(Color.web(INK));
            p.setStrokeWidth(width);
            p.setStrokeLineCap(StrokeLineCap.ROUND);
            p.setStrokeLineJoin(StrokeLineJoin.ROUND);
        }
        return p;
    }

    // 沿角色中线镜像。瞳孔另行放置，保证双眼朝同一方向看。
    private static Group mirror(Node n) {
        Group g = new Group(n);
        g.getTransforms().add(new Scale(-1, 1, 96, 0));
        return g;
    }

    private static Node lens() {
        return path(null,1.85,"M43 70 H52 M52 73 C52 60 57 58 70 58 S89 60 89 73 S83 89 70 89 S52 85 52 73Z");
    }

    private static Node foot() {
        return path(GRAY,2,"M65 181 Q59 188 54 190 C47 194 51 200 58 197 C56 204 69 200 74 197 Q79 194 79 185Z");
    }

    private static final class Eye {
        final Group pupil, root;
        final Node lid = path(null,2.1,"M-8 0 Q0 7 8 0");
        final Node brow = path(null,1.9,"M-8 -9 L8 -9");
        final int side;
        Eye(int x) {
            side = x < 96 ? -1 : 1;
            pupil = new Group(new Ellipse(0,0,7,9.5), new Circle(2,-3.5,3.1,Color.WHITE),
                    new Circle(0,2.5,1.45,Color.WHITE));
            ((Ellipse)pupil.getChildren().getFirst()).setFill(Color.web(INK));
            root = new Group(pupil,lid,brow);
            root.setTranslateX(x);
            root.setTranslateY(74);
        }
        void pose(double dx, double dy, double closed, Gesture.Sample g) {
            double frown = g.of(CROSS), thought = g.of(THINK), sad = g.of(SAD);
            double focus = frown + thought + sad + g.of(WAIT) + g.of(OPEN) + g.of(GULP);
            dx = dx*(1-focus)+4*frown+4*thought-4*g.of(WAIT);
            dy = dy*(1-focus)-1*thought+2*frown-3*(g.of(OPEN)+g.of(GULP)+g.of(WAIT));
            closed = max(closed,max(g.shut(),max(sad,g.of(JUMP))));
            lid.setScaleY(g.of(JUMP) > .75 ? -1 : 1);
            brow.setOpacity(max(frown,max(sad,thought)));
            brow.setRotate(side*(-18*frown+21*sad+10*thought));
            brow.setTranslateY(-1*thought+frown);
            pupil.setTranslateX(dx);
            pupil.setTranslateY(dy);
            pupil.setScaleY(max(.02,1-closed-.32*frown-.20*thought));
            lid.setVisible(closed > .8);
            pupil.setVisible(!lid.isVisible());
        }
    }

    // 发根两端固定在头部轮廓上，只改变发梢与曲线控制点。
    private static final class Tuft {
        final CubicCurveTo outside = new CubicCurveTo();
        final QuadCurveTo inside = new QuadCurveTo();
        // 身体与呆毛共用一条闭合轮廓，发根之间没有横穿的描边。
        final Path silhouette = new Path(new MoveTo(64,108),
                new CubicCurveTo(30,83,41,39,67,25), outside, inside,
                new CubicCurveTo(130,1,176,68,128,108),
                new CubicCurveTo(146,166,137,175,127,181),
                new CubicCurveTo(117,190,75,190,65,181),
                new CubicCurveTo(55,175,46,166,64,108), new ClosePath());
        double offset, speed;
        Tuft() {
            silhouette.setFill(Color.web(BLUE));
            silhouette.setStroke(Color.web(INK));
            silhouette.setStrokeWidth(2);
            silhouette.setStrokeLineJoin(StrokeLineJoin.ROUND);
            silhouette.setStrokeLineCap(StrokeLineCap.ROUND);
        }
        void pose(double t,double dt,double force) {
            // 小步积分阻尼弹簧，低帧率时也不会甩出窗口。
            double target = 1.15*sin(t*PI*2/3.2-.8) + 6*force;
            for (double remaining=min(dt,.1); remaining>0; remaining-=.005) {
                double h=min(remaining,.005);
                speed += h*(480*(target-offset)-16*speed);
                offset += h*speed;
            }
            double d = 6*tanh(offset/6);
            outside.setControlX1(57); outside.setControlY1(20);
            outside.setControlX2(64+d*.7); outside.setControlY2(9+d*.24);
            outside.setX(76+d); outside.setY(8+d*.34);
            inside.setControlX(66+d*.55); inside.setControlY(17);
            inside.setX(74); inside.setY(22);
        }
    }
    // 上喙、口腔、舌头与下喙分层，合嘴时保留原先的喙轮廓。
    private static final class Beak {
        private final Node jaw = path(GRAY,1.55,"M88 83 Q96 100 104 83Z");
        private final Node mouth = path("#662439",1.55,"M86 83 C86 104 106 104 106 83Z");
        private final Node tongue = path("#fc8990",0,"M90 94 Q96 90 102 94 Q96 101 90 94Z");
        private final Node upper = path(GRAY,1.55,"M86 83 C89 74 103 74 106 83 Q96 88 86 83Z");
        private final Scale gap = new Scale(1,1,96,83);
        private final Group inside = new Group(mouth,tongue);
        final Group root = new Group(jaw,inside,upper);
        Beak() { inside.getTransforms().add(gap); }

        void open(double amount) {
            inside.setVisible(amount > .01);
            gap.setY(amount);
            upper.setTranslateY(-1.4*amount);
            jaw.setTranslateY(8.5*amount);
            root.setScaleX(1+.18*amount);
        }
    }

    private final Beak beak = new Beak();
    private final Rotate lean = new Rotate(0,96,178);
    private final Node leftFoot = foot(), rightFoot = foot();
    private final Wing left = new Wing(), right = new Wing();
    private final Eye a = new Eye(74), b = new Eye(118);
    private final Tuft tuft = new Tuft();
    private final Scale chest = new Scale(1,1,96,187);
    private final Group root;
    Penguin() {
        right.ring.setCenterX(192-left.ring.getCenterX());
        var body = new Group(
            path(BLUE,2,"M136 170 C161 153 147 179 132 179Z"),
            tuft.silhouette,
            path("white",0,"M96 77 C94 42 64 35 53 62 Q39 92 66 108 Q49 165 76 184 Q96 188.5 116 184 Q143 165 126 108 Q153 92 139 62 C128 35 98 42 96 77Z"),
            path(null,1.6,"M66 108 Q39 92 53 62 C64 35 94 42 96 77 C98 42 128 35 139 62 Q153 92 126 108"),
            a.root,b.root,lens(),mirror(lens()),path(null,1.85,"M89 71 Q96 68 103 71"),
            beak.root,
            left.ring,right.ring,left.shape,mirror(right.shape));
        body.getTransforms().addAll(lean,chest);
        root = new Group(leftFoot,mirror(rightFoot),body);
    }

    // 各通道独立取样，呼吸、眨眼和敲击可同时发生。
    void pose(double t, double dx, double dy, double blink, double ready, double dt, Gesture.Sample g) {
        double l = left.impact(t), r = right.impact(t);
        double sad = g.of(SAD), wait = g.of(WAIT), cross = g.of(CROSS), think = g.of(THINK);
        double wave = g.of(WAVE), flight = g.flight(), crouch = g.crouch();
        tuft.pose(t,dt,l-r+wave*g.swing()+.85*g.nod()-sad+flight-crouch);
        double breath = sin(t*PI*2/3.2);
        // 跳跃时缩腿腾出顶部空间，固定格子内不裁掉呆毛。落地的二次压缩比起跳小。
        double squash = .105*crouch+.104*flight+.14*sad+.058*g.nod()+.018*max(l,r);
        chest.setY(1+.014*breath-squash);
        chest.setX(1-.006*breath+.44*squash-.07*flight);
        lean.setAngle(3*wave+6*wait-5*sad+5*cross-4*think+1.7*wave*g.swing());
        root.setTranslateY(-18*flight);
        leftFoot.setRotate(26*flight);
        rightFoot.setRotate(26*flight);
        leftFoot.setTranslateY(-5*flight);
        rightFoot.setTranslateY(-5*flight);
        a.pose(dx,dy,blink,g);
        b.pose(dx,dy,blink,g);
        beak.open(g.gape());
        left.pose(t,ready,breath,r,g,true);
        right.pose(t,ready,breath,l,g,false);
    }

    void cancelTaps() {
        left.cancel();
        right.cancel();
    }

    Group node() { return root; }

    void strike(boolean isLeft, double contact) {
        (isLeft ? left : right).strike(contact);
    }
}
