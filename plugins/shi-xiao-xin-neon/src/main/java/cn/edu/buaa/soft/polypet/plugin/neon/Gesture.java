package cn.edu.buaa.soft.polypet.plugin.neon;

import static java.lang.Math.*;

/** 八个表情共用动作表里的时长，菜单、预览和真实角色使用相同动作名。 */
enum Gesture {
    WAVE("waving", "挥手"), JUMP("jumping", "跳跃"), WAIT("waiting", "在吗"),
    SAD("failed", "沮丧"), CROSS("arms-crossed", "抱臂"), THINK("review", "思考"),
    OPEN("mouth-open", "张嘴"), GULP("swallow", "吞咽");

    final String id;
    final String label;

    Gesture(String id, String label) {
        this.id = id;
        this.label = label;
    }

    /** 动作进度在 0～1 之间。张嘴可无限保持末帧，吞咽首帧接续张嘴。 */
    Sample sample(double progress) {
        double p = clamp(progress, 0, 1);
        double mix = switch (this) {
            case OPEN -> smooth((p-.17)/.48);
            case GULP -> 1-smooth((p-.1)/.14);
            case JUMP -> envelope(p,.28,.70);
            case SAD -> envelope(p,.30,.72);
            default -> envelope(p,.23,.76);
        };
        return new Sample(this,p,mix);
    }

    static double smooth(double x) {
        x = clamp(x,0,1);
        return x*x*(3-2*x);
    }

    private static double envelope(double p,double in,double out) {
        return smooth(p/in)*smooth((1-p)/(1-out));
    }

    // 只传递数值，避免上一动作的临时变换残留在下一动作。
    record Sample(Gesture kind, double phase, double weight) {
        static final Sample REST = new Sample(null,0,0);
        double of(Gesture gesture) { return kind == gesture ? weight : 0; }

        double gape() { return of(OPEN)+of(GULP)+.52*of(JUMP)+.30*of(WAVE); }
        double nod() {
            return kind == GULP ? smooth((phase-.32)/.18)*smooth((.76-phase)/.26) : 0;
        }
        double shut() {
            return kind == GULP ? smooth((phase-.15)/.13)*smooth((.78-phase)/.19) : 0;
        }
        double swing() { return sin(phase*PI*6); }
        double flight() {
            double u = clamp((phase-.22)/.53,0,1);
            return kind == JUMP ? 4*u*(1-u) : 0;
        }
        double crouch() {
            if (kind != JUMP) return 0;
            return smooth(phase/.13)*smooth((.24-phase)/.11)
                    + .8*smooth((phase-.71)/.115)*smooth((1-phase)/.175);
        }
    }
}
