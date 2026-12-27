package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OcclusionTest {
    private final Rect logical = new Rect(-100, 40, 100, 80);
    private final Rect physical = new Rect(-150, 60, 150, 120);
    private final Occlusion.Layer self = new Occlusion.Layer(physical, true);
    private final Occlusion.Layer left = new Occlusion.Layer(new Rect(-200, 0, 125, 300), false);
    private final Occlusion.Layer right = new Occlusion.Layer(new Rect(-75, 0, 180, 300), false);

    @Test void overlappingWindowsAboveCanCoverTheWholeStage() {
        assertEquals(List.of(), Occlusion.visible(logical, physical, List.of(left, right, self)));
        assertEquals(List.of(new Rect(-50,40,50,80)),
                Occlusion.visible(logical, physical, List.of(left, self, right)));
    }

    @Test void centralHoleLeavesFourNonOverlappingPieces() {
        var hole = new Occlusion.Layer(new Rect(-120,90,90,60),false);
        var parts = Occlusion.visible(logical,physical,List.of(hole, hole, self));
        assertEquals(4, parts.size());
        assertEquals(5600, parts.stream().mapToDouble(r -> r.width()*r.height()).sum());
        for (var part : parts) {
            assertTrue(logical.contains(part));
            assertFalse(part.intersects(new Rect(-80,60,60,40),0));
        }
    }

    @Test void unknownOrAmbiguousWindowAndLocalPopupsStayProtected() {
        var all = List.of(logical);
        assertEquals(all, Occlusion.visible(logical,physical,List.of(left)));
        assertEquals(all, Occlusion.visible(logical,physical,List.of(left, self, self)));
        assertEquals(all, Occlusion.visible(logical,physical,List.of(new Occlusion.Layer(left.bounds(), true),self)));
        assertEquals(all, Occlusion.visible(logical,physical,List.of(self, left)));
    }
}
