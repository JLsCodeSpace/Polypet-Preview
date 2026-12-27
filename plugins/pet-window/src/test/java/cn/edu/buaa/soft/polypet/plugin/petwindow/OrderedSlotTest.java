package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrderedSlotTest {

    private final FakeContext owner = new FakeContext();
    private int refreshes;
    private final OrderedSlot<MenuItem> slot = new OrderedSlot<>(owner, MenuItem::order, () -> refreshes++);

    @Test
    void itemsAreSortedByOrderThenByWhenTheyWereAdded() {
        MenuItem exit = item("退出", MenuItem.ORDER_LAST);
        MenuItem center = item("插件中心", 0);
        MenuItem settings = item("设置", 0);
        MenuItem first = item("最前", -5);
        slot.add(exit);
        slot.add(center);
        slot.add(settings);
        slot.add(first);

        assertEquals(List.of(first, center, settings, exit), slot.items());
    }

    @Test
    void addingAndRemovingRefreshesTheOwnerOnItsUiThread() {
        Disposable handle = slot.add(item("插件中心", 0));
        assertEquals(0, refreshes);
        owner.runUi();
        assertEquals(1, refreshes);

        handle.dispose();
        owner.runUi();
        assertEquals(List.of(), slot.items());
        assertEquals(2, refreshes);
    }

    @Test
    void removingTwiceIsHarmless() {
        MenuItem kept = item("保留", 0);
        slot.add(kept);
        Disposable handle = slot.add(item("移除", 0));

        handle.dispose();
        handle.dispose();

        assertEquals(List.of(kept), slot.items());
    }

    @Test
    void sameItemAddedTwiceIsTwoEntries() {
        MenuItem twice = item("两次", 0);
        Disposable first = slot.add(twice);
        slot.add(twice);

        first.dispose();

        assertEquals(List.of(twice), slot.items());
    }

    @Test
    void nullItemIsRejected() {
        assertThrows(NullPointerException.class, () -> slot.add(null));
    }

    @Test
    void ownerUnloadRemovesEverything() {
        slot.add(item("插件中心", 0));
        slot.add(item("设置", 0));

        owner.close();

        assertEquals(List.of(), slot.items());
    }

    private static MenuItem item(String label, int order) {
        return new MenuItem(label, order, () -> { });
    }
}
