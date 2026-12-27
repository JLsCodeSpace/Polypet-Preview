package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import java.util.*;

/** 无窗口、无时钟的矩形分配器。边缘候选可利用同侧空位和保护区之间的窄缝。 */
final class LayoutEngine {
    static final double GAP = 10;
    enum Mode { FULL, REDUCED, FOLDED, WAIT }
    enum Reason { NONE, NO_SPACE, USER }
    record Size(double w, double h) {
        Size {
            if (!Rect.valid(0, 0, w, h)) throw new IllegalArgumentException("卡片尺寸无效");
        }
    }
    record Item(long id, Size full, Size min, Size fold, int priority, boolean active,
                boolean collapsed, Rect fixed, Rect previous) {
        Item {
            Objects.requireNonNull(full);
            if (min != null && (min.w > full.w || min.h > full.h))
                throw new IllegalArgumentException("最小尺寸不能超过完整尺寸");
        }
    }
    record Placement(Mode mode, Rect bounds, Reason reason) {}

    Map<Long, Placement> plan(Rect pet, Rect area, List<Rect> reserved, List<Item> requests) {
        var order = requests.stream().sorted(Comparator
                .comparing((Item i) -> !i.active)
                .thenComparing(i -> i.fixed == null)
                .thenComparing(Comparator.comparingInt(Item::priority).reversed())
                .thenComparingLong(Item::id)).toList();
        var occupied = new ArrayList<>(reserved);
        occupied.add(pet);
        var result = new LinkedHashMap<Long, Placement>();
        for (Item item : order) {
            if (result.containsKey(item.id)) throw new IllegalArgumentException("重复的布局身份");
            Placement p = place(item, pet, area, occupied);
            result.put(item.id, p);
            if (p.bounds != null) occupied.add(p.bounds);
        }
        return result;
    }

    private Placement place(Item item, Rect pet, Rect area, List<Rect> occupied) {
        if (!item.collapsed) {
            Rect r = find(item, item.full, pet, area, occupied);
            if (r != null) return new Placement(Mode.FULL, r, Reason.NONE);
            if (item.min != null && !item.full.equals(item.min)) {
                r = find(item, item.min, pet, area, occupied);
                if (r != null) return new Placement(Mode.REDUCED, r, Reason.NO_SPACE);
            }
        }
        Reason reason = item.collapsed ? Reason.USER : Reason.NO_SPACE;
        Rect r = item.fold == null ? null : find(item, item.fold, pet, area, occupied);
        return new Placement(r == null ? Mode.WAIT : Mode.FOLDED, r, reason);
    }

    private Rect find(Item item, Size size, Rect pet, Rect area, List<Rect> occupied) {
        double w = size.w, h = size.h;
        if (w > area.width() || h > area.height()) return null;
        Rect preferred = item.fixed != null ? item.fixed : item.previous;
        if (preferred != null) {
            Rect old = new Rect(preferred.x(), preferred.y(), w, h).inside(area);
            if (free(old, occupied)) return old;
        }
        double top = pet.y() - GAP - h, bottom = pet.bottom() + GAP;
        double left = pet.x() - GAP - w, right = pet.right() + GAP;
        double x = pet.cx() - w / 2, y = pet.cy() - h / 2;
        var candidates = List.of(new Rect(x, top, w, h), new Rect(x, bottom, w, h),
                new Rect(left, y, w, h), new Rect(right, y, w, h),
                new Rect(left, top, w, h), new Rect(right, top, w, h),
                new Rect(left, bottom, w, h), new Rect(right, bottom, w, h));
        if (preferred == null) {
            for (var candidate : candidates) {
                Rect r = candidate.inside(area);
                if (free(r, occupied)) return r;
            }
        }
        // 空矩形可以向目标滑动直到碰到屏幕边或某个障碍的边。枚举这些临界坐标，
        // 优先靠近原位置，避免拖动一两个像素时反复换边。
        double tx = preferred == null ? x : preferred.x();
        double ty = preferred == null ? top : preferred.y();
        var xs = new TreeSet<>(List.of(area.x(), area.right()-w, tx, x));
        var ys = new TreeSet<>(List.of(area.y(), area.bottom()-h, ty, y));
        for (Rect b : occupied) {
            xs.add(b.x() - GAP - w);
            xs.add(b.right() + GAP);
            ys.add(b.y() - GAP - h);
            ys.add(b.bottom() + GAP);
        }
        Rect best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (double px : xs) {
            if (px < area.x() || px + w > area.right()) continue;
            for (double py : ys) {
                if (py < area.y() || py + h > area.bottom()) continue;
                double cost = Math.hypot(tx - px, ty - py);
                if (cost >= distance) continue;
                Rect r = new Rect(px, py, w, h);
                if (free(r, occupied)) {
                    best = r;
                    distance = cost;
                }
            }
        }
        return best;
    }

    private boolean free(Rect r, List<Rect> occupied) {
        for (Rect b : occupied) if (b.intersects(r, GAP - 1e-6)) return false;
        return true;
    }
}
