package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Slot;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.tray.TrayMenu;
import javafx.scene.Node;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PetTrayPluginTest {

    private final FakeContext trayOwner = new FakeContext();
    private final OrderedSlot<MenuItem> trayItems = new OrderedSlot<>(trayOwner, MenuItem::order, () -> { });
    private final RecordingPet pet = new RecordingPet();
    private final FakeContext ctx = new FakeContext().with(Pet.KEY, pet).with(TrayMenu.KEY, () -> trayItems);

    @Test
    void addsShowHideAtTheTopOfTheTrayMenu() {
        trayItems.add(new MenuItem("退出", MenuItem.ORDER_LAST, () -> { }));

        new PetTrayPlugin().apply(ctx, null);

        assertEquals(List.of("显示/隐藏桌宠", "退出"), trayItems.items().stream().map(MenuItem::label).toList());
    }

    @Test
    void clickingTogglesThePetOnTheUiThread() {
        new PetTrayPlugin().apply(ctx, null);
        Runnable click = trayItems.items().getFirst().action();

        click.run();
        assertEquals(List.of(), pet.calls);
        ctx.runUi();
        click.run();
        ctx.runUi();

        assertEquals(List.of("hide", "show"), pet.calls);
    }

    @Test
    void unloadTakesTheItemOffTheTrayMenu() {
        new PetTrayPlugin().apply(ctx, null);

        ctx.close();

        assertEquals(List.of(), trayItems.items());
    }

    /** 记录显示、隐藏请求的桌宠，初始为可见。 */
    private static final class RecordingPet implements Pet {
        private final List<String> calls = new ArrayList<>();
        private boolean shown = true;

        @Override
        public void play(String action) {
        }

        @Override
        public void show() {
            calls.add("show");
            shown = true;
        }

        @Override
        public void hide() {
            calls.add("hide");
            shown = false;
        }

        @Override
        public boolean isShown() {
            return shown;
        }

        @Override
        public Slot<Node> hud() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Slot<MenuItem> menu() {
            throw new UnsupportedOperationException();
        }
    }
}
