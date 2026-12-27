package cn.edu.buaa.soft.polypet.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class MenuItemTest {

    private static final Runnable NOTHING = () -> { };

    @Test
    void twoArgumentConstructorUsesDefaultOrder() {
        assertEquals(MenuItem.ORDER_DEFAULT, new MenuItem("插件中心", NOTHING).order());
    }

    @Test
    void rejectsBlankLabel() {
        assertThrows(IllegalArgumentException.class, () -> new MenuItem("", NOTHING));
        assertThrows(IllegalArgumentException.class, () -> new MenuItem("  ", 1, NOTHING));
    }

    @Test
    void rejectsNullLabelOrAction() {
        assertThrows(NullPointerException.class, () -> new MenuItem(null, NOTHING));
        assertThrows(NullPointerException.class, () -> new MenuItem("退出", MenuItem.ORDER_LAST, null));
    }
}
