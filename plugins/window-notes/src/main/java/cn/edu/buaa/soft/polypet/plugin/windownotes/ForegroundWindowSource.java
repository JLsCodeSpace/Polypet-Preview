package cn.edu.buaa.soft.polypet.plugin.windownotes;

import java.util.List;
import java.util.Objects;

/** 单线程使用。查询失败和系统切换界面不能推断为用户已经离开。 */
interface ForegroundWindowSource {
    enum Kind { EXTERNAL, IGNORED, DESKTOP, UNKNOWN }

    record Sample(Kind kind, WindowSnapshot window) {
        public Sample {
            if ((Objects.requireNonNull(kind) == Kind.EXTERNAL) != (window != null)) {
                throw new IllegalArgumentException("仅外部窗口可携带快照");
            }
        }

        static Sample external(WindowSnapshot window) {
            return new Sample(Kind.EXTERNAL, window);
        }

        static Sample of(Kind kind) {
            return new Sample(kind, null);
        }
    }

    Sample foreground();

    List<WindowSnapshot> windows();

    boolean alive(WindowSnapshot.Identity identity);
}
