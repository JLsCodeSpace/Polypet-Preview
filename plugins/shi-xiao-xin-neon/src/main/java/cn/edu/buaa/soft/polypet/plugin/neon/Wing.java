package cn.edu.buaa.soft.polypet.plugin.neon;

import javafx.scene.paint.Color;
import javafx.scene.shape.*;

import static cn.edu.buaa.soft.polypet.plugin.neon.Gesture.*;
import static java.lang.Math.*;

// 翼根贴住脸颊，开放路径只对外缘描边，肩部与身体共用蓝色填充。
final class Wing {
    static final double STROKE = .115;
    private final CubicCurveTo outer = new CubicCurveTo(), bottom = new CubicCurveTo(),
            tip = new CubicCurveTo(), inner = new CubicCurveTo();
    final Path shape = new Path(new MoveTo(58,103),outer,bottom,tip,inner);
    final Ellipse ring = new Ellipse(75,161,11,2.6);
    private double contact = -10, from;
    void cancel() { contact = -10; from = 0; }

    double impact(double t) {
        return smooth((t-contact+.05)/.07)*(1-smooth((t-contact-.02)/.16));
    }

    Wing() {
        shape.setFill(Color.web("#064995"));
        shape.setStroke(Color.web("#080f1c"));
        shape.setStrokeWidth(2);
        shape.setStrokeLineJoin(StrokeLineJoin.ROUND);
        ring.setFill(null);
        ring.setStroke(Color.web("#2296e9"));
        ring.setStrokeWidth(1.4);
    }

    void strike(double nextContact) {
        from = amount(nextContact - STROKE);
        contact = nextContact;
    }

    // 先反向提腕，快速落下，短暂停留后回弹到略高于准备姿势的位置。
    double amount(double t) {
        double age = t-contact;
        if (age < 0) {
            double u = age+STROKE;
            return from+(-.16-from)*smooth(u/.043)+1.16*smooth((u-.043)/.072);
        }
        return 1-1.09*smooth((age-.026)/.145)+.09*smooth((age-.171)/.11);
    }

    void pose(double t, double lift, double breath, double other, Gesture.Sample g, boolean left) {
        double u = (t-contact)/.24;
        ring.setVisible(u>=0 && u<1);
        if (ring.isVisible()) {
            ring.setOpacity(.75*(1-u));
            ring.setScaleX(.4+u);
            ring.setScaleY(.5+u);
        }
        // 下垂、收于胸前和下击三种姿态共享同一组曲线。外弧先鼓起，翼尖圆钝，内弧回到颊下。
        double cross = g.of(CROSS), think = g.of(THINK), wait = g.of(WAIT);
        lift = max(lift, cross + think + (left ? 0 : .85*wait));
        double h = amount(t);

        double sway = breath*(1-lift);
        double lag = 2.6*(h-amount(t-.032));
        double x = 63 + 10*lift + 2*h + sway;
        x += (left ? 34 : 32)*cross + (left ? 0 : 21)*think - 8*g.of(SAD);
        double y = 164 - 30*lift + 27*h - 2*other;
        y += (left ? 5 : -5)*cross + (left ? 0 : 8)*think + 5*g.of(SAD);
        double elbowX = 41 + 5*lift - 2*h + sway - lag;
        double elbowY = 133 - 16*lift + 12*h;
        curve(outer,48+3*lift,111-2*lift,elbowX,elbowY-10+2*lift,elbowX,elbowY);
        curve(bottom,elbowX,elbowY+15-4*lift,x-12,y,x,y);
        curve(tip,x+10,y,x+14,y-8+lift,x+8,y-17+5*lift-3*h);
        curve(inner,x+2,y-26+9*lift-6*h,59+6*lift,123-9*lift,66,108);
        double wave = left ? g.of(WAVE) : 0;
        double rise = wave + g.of(JUMP) + (left ? wait : 0);
        if (rise > 0) raise(rise, wave*g.swing(), g.of(JUMP));
        if (think > 0 && left) {
            blend(outer,think,52,115,44,121,46,131);
            blend(bottom,think,48,145,62,147,78,131);
            blend(tip,think,89,120,104,100,95,95);
            blend(inner,think,87,89,78,106,66,108);
        }
    }

    // 翼尖先向外划弧，再举过肩膀，避免直接插值时鳍收缩到脸上。
    private void raise(double rise,double swing,double jump) {
        double x = 23 + 8*swing - 4*jump, y = 59 - 5*swing + 16*jump;
        // 先与水平展开姿势插值，再过渡到举鳍姿势。全程固定两个肩部端点。
        double spread = min(1,2*rise);
        blend(outer,spread,44,107,32,103,20,101);
        blend(bottom,spread,6,98,2,111,14,119);
        blend(tip,spread,25,128,42,133,55,128);
        blend(inner,spread,64,125,67,117,66,108);
        double up = max(0,2*rise-1);
        blend(outer,up,50,99,x+14,y+13,x+7,y+3);
        blend(bottom,up,x,y-7,x-12,y-4,x-12,y+8);
        blend(tip,up,x-12,y+21,24,113,48,124);
        blend(inner,up,59,129,70,119,66,108);
    }

    private void blend(CubicCurveTo c,double a,double x1,double y1,
                       double x2,double y2,double x,double y) {
        curve(c,c.getControlX1()*(1-a)+x1*a,c.getControlY1()*(1-a)+y1*a,
                c.getControlX2()*(1-a)+x2*a,c.getControlY2()*(1-a)+y2*a,
                c.getX()*(1-a)+x*a,c.getY()*(1-a)+y*a);
    }

    private void curve(CubicCurveTo c,double ax,double ay,double bx,double by,double x,double y) {
        c.setControlX1(ax); c.setControlY1(ay);
        c.setControlX2(bx); c.setControlY2(by);
        c.setX(x); c.setY(y);
    }
}
