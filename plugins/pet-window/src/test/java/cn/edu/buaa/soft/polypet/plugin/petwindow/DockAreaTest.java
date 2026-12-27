package cn.edu.buaa.soft.polypet.plugin.petwindow;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DockAreaTest {

    /** 1000 × 800 的可见区域里放一只 200 宽、脚底离顶边 190 的桌宠：基准点横向 100–900，纵向 190–800。 */
    private final DockArea area = DockArea.of(new Rectangle2D(0, 0, 1000, 800), 200, 190);

    @Test
    void clampKeepsTheWholePetInside() {
        assertEquals(new Point2D(0, 0), area.clamp(-50, -50));
        assertEquals(new Point2D(800, 610), area.clamp(900, 700));
        assertEquals(new Point2D(300, 200), area.clamp(300, 200));
    }

    @Test
    void placementIsAShareOfTheRoomAndRoundTrips() {
        Placement placement = area.placementOf(0, 400, 610);

        assertEquals(new Placement(0, 0.5, 1), placement);
        assertEquals(new Point2D(400, 610), area.cornerOf(placement));
    }

    @Test
    void sameShareLandsInTheMatchingPlaceOnAnotherResolution() {
        DockArea wide = DockArea.of(new Rectangle2D(0, 0, 1920, 1040), 200, 190);

        assertEquals(new Point2D(860, 850), wide.cornerOf(new Placement(0, 0.5, 1)));
    }

    @Test
    void petNearAnEdgeStaysAgainstItAfterTheScreenChanges() {
        Placement nearLeft = area.placementOf(0, DockArea.EDGE - 1, 300);
        Placement nearRight = area.placementOf(0, 800 - DockArea.EDGE + 1, 300);

        assertEquals(0, nearLeft.x());
        assertEquals(1, nearRight.x());
    }

    @Test
    void placementOutsideTheAreaIsClampedFirst() {
        assertEquals(new Placement(0, 1, 0), area.placementOf(0, 5_000, -5_000));
    }

    @Test
    void areaSmallerThanThePetCentresIt() {
        DockArea tiny = DockArea.of(new Rectangle2D(0, 0, 100, 100), 200, 190);

        assertEquals(new Point2D(-50, -45), tiny.clamp(300, 300));
        assertEquals(new Point2D(-50, -45), tiny.cornerOf(new Placement(0, 0.3, 0.7)));
    }

    @Test
    void placementRejectsMeaninglessValuesAndClampsRatios() {
        assertThrows(IllegalArgumentException.class, () -> new Placement(-1, 0.5, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new Placement(0, Double.NaN, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new Placement(0, 0.5, Double.POSITIVE_INFINITY));
        assertEquals(new Placement(0, 1, 0), new Placement(0, 1.7, -0.2));
    }
}
