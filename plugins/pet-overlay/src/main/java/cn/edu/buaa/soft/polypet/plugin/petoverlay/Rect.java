package cn.edu.buaa.soft.polypet.plugin.petoverlay;

/** 统一采用 JavaFX 逻辑坐标。允许负坐标，禁止非有限值和空矩形。 */
record Rect(double x, double y, double width, double height) {
    Rect {
        if (!valid(x, y, width, height)) throw new IllegalArgumentException("矩形尺寸或位置无效");
    }

    static boolean valid(double x, double y, double w, double h) {
        return w > 0 && h > 0 && Double.isFinite(x) && Double.isFinite(y)
                && Double.isFinite(x + w) && Double.isFinite(y + h);
    }

    double right() { return x + width; }
    double bottom() { return y + height; }
    double cx() { return x + width / 2; }
    double cy() { return y + height / 2; }

    boolean contains(Rect r) {
        return x <= r.x && y <= r.y && right() >= r.right() && bottom() >= r.bottom();
    }

    boolean intersects(Rect r, double gap) {
        return x < r.right() + gap && r.x < right() + gap && y < r.bottom() + gap && r.y < bottom() + gap;
    }

    Rect move(double dx, double dy) { return new Rect(x + dx, y + dy, width, height); }

    Rect inside(Rect bounds) {
        return new Rect(Math.clamp(x, bounds.x, Math.max(bounds.x, bounds.right() - width)),
                Math.clamp(y, bounds.y, Math.max(bounds.y, bounds.bottom() - height)), width, height);
    }
}
