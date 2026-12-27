package cn.edu.buaa.soft.polypet.plugin.filestaging;

import javafx.scene.shape.SVGPath;

/** 只保存轮廓数据，每个控件独占自己的图形节点。 */
enum StagingIcon {
    FOLDER("M1 6 V3 Q1 1 3 1 H9 L12 4 H21 Q23 4 23 6 V16 Q23 18 21 18 H3 Q1 18 1 16 Z M1 7 H23"),
    PASTE("M5 3 H3 Q2 3 2 4 V14 Q2 15 3 15 H13 Q14 15 14 14 V4 Q14 3 13 3 H11 "
            + "M5 1 H11 V5 H5 Z M5 8 H11 M5 11 H9"),
    RECOVER("M1 2 V6 H5 M1 6 A7 7 0 1 1 2 12 M8 4 V8 L11 10"),
    SETTINGS("M1 4 H4 M8 4 H15 M1 12 H8 M12 12 H15 M4 4 A2 2 0 1 0 8 4 A2 2 0 1 0 4 4 "
            + "M8 12 A2 2 0 1 0 12 12 A2 2 0 1 0 8 12"),
    FILE("M2 1 H10 L15 6 V17 H2 Z M10 1 V6 H15 M5 10 H12 M5 13 H10"),
    INBOX("M18 8 H10 L2 24 V37 Q2 40 5 40 H47 Q50 40 50 37 V24 L42 8 H34 "
            + "M2 24 H17 L20 30 H32 L35 24 H50 M26 1 V20 M19 13 L26 20 L33 13");

    private final String path;

    StagingIcon(String path) {
        this.path = path;
    }

    String path() {
        return path;
    }

    SVGPath draw() {
        SVGPath icon = new SVGPath();
        icon.setContent(path);
        icon.getStyleClass().add("staging-icon");
        return icon;
    }
}
