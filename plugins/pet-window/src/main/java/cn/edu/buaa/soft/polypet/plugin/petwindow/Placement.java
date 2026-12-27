package cn.edu.buaa.soft.polypet.plugin.petwindow;

/**
 * 桌宠的位置，记成"在可活动范围里的比例"而不是屏幕坐标：分辨率、缩放或任务栏变化后，桌宠仍落在对应的地方。
 * 换算由 {@link DockArea} 完成。由 Jackson 读写到 {@code placement.json}。
 *
 * @param screen 第几块屏幕：0 是主屏，其余按系统给出的顺序排在后面
 * @param x      从左到右的比例，0 为最左，1 为最右
 * @param y      从上到下的比例，0 为最高，1 为站在可见区域底边（任务栏上沿）
 */
record Placement(int screen, double x, double y) {

    /** 第一次启动时的位置：主屏右下角，站在任务栏上。 */
    static final Placement DEFAULT = new Placement(0, 0.9, 1.0);

    /**
     * 校验并把比例限制在 0 到 1 之间。
     *
     * @throws IllegalArgumentException 屏幕序号为负，或比例不是有限的数
     */
    Placement {
        if (screen < 0) {
            throw new IllegalArgumentException("屏幕序号不能为负");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException("位置比例必须是有限的数");
        }
        x = Math.clamp(x, 0.0, 1.0);
        y = Math.clamp(y, 0.0, 1.0);
    }
}
