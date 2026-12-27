package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import java.util.ArrayList;
import java.util.List;

/** 仅保留位于本程序窗口以上的外部遮挡。坐标在此之前统一到物理像素。 */
final class Occlusion {
    record Layer(Rect bounds, boolean local) {}

    // 同一进程可能有多个相邻的 Stage。没有唯一匹配时，保留完整保护区。
    static List<Rect> visible(Rect logical, Rect physical, List<Layer> layers) {
        int index = -1;
        for (int i = 0; i < layers.size(); i++) {
            var layer = layers.get(i);
            if (layer.local && matches(layer.bounds, physical)) {
                if (index >= 0) return List.of(logical);
                index = i;
            }
        }
        if (index <= 0) return List.of(logical);
        List<Rect> parts = List.of(physical);
        for (int i = 0; i < index; i++) {
            var layer = layers.get(i);
            if (layer.local || !physical.intersects(layer.bounds, 0)) continue;
            var next = new ArrayList<Rect>();
            for (var part : parts) subtract(part, layer.bounds, next);
            if (next.isEmpty()) return List.of();
            // 限制碎片数量，避免给布局器的边界枚举引入大量候选。
            if (next.size() > 16) return List.of(logical);
            parts = next;
        }
        double sx = logical.width() / physical.width(), sy = logical.height() / physical.height();
        return parts.stream().map(p -> new Rect(logical.x() + (p.x() - physical.x()) * sx,
                logical.y() + (p.y() - physical.y()) * sy, p.width() * sx, p.height() * sy)).toList();
    }

    private static boolean matches(Rect a, Rect b) {
        return Math.abs(a.x()-b.x()) <= 2 && Math.abs(a.y()-b.y()) <= 2
                && Math.abs(a.right()-b.right()) <= 2 && Math.abs(a.bottom()-b.bottom()) <= 2;
    }

    private static void subtract(Rect r, Rect cover, List<Rect> out) {
        if (!r.intersects(cover, 0)) {
            out.add(r);
            return;
        }
        double x = Math.max(r.x(), cover.x()), y = Math.max(r.y(), cover.y());
        double right = Math.min(r.right(), cover.right()), bottom = Math.min(r.bottom(), cover.bottom());
        if (y > r.y()) out.add(new Rect(r.x(), r.y(), r.width(), y-r.y()));
        if (bottom < r.bottom()) out.add(new Rect(r.x(), bottom, r.width(), r.bottom()-bottom));
        if (x > r.x()) out.add(new Rect(r.x(), y, x-r.x(), bottom-y));
        if (right < r.right()) out.add(new Rect(right, y, r.right()-right, bottom-y));
    }
}
