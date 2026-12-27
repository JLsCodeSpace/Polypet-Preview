package cn.edu.buaa.soft.polypet.plugin.filestaging;

import java.util.Objects;

/** 各入口独立选择保存方式，默认轻量加入、复制输出。 */
record StagingPreferences(Intake drop, Intake paste, Output drag, Output take, Output zip) {
    static final StagingPreferences DEFAULT = new StagingPreferences(
            Intake.REFERENCE, Intake.REFERENCE, Output.COPY, Output.COPY, Output.COPY);

    StagingPreferences {
        Objects.requireNonNull(drop, "拖入方式");
        Objects.requireNonNull(paste, "粘贴方式");
        Objects.requireNonNull(drag, "拖出方式");
        Objects.requireNonNull(take, "取出方式");
        Objects.requireNonNull(zip, "打包方式");
    }

    enum Intake {
        REFERENCE("只存原路径"), COPY("复制到暂存区"), MOVE("移动到暂存区");

        private final String label;

        Intake(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    enum Output {
        COPY, MOVE
    }
}
