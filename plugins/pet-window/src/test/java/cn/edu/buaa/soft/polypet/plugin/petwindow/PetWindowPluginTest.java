package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.Interceptor;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.input.Device;
import cn.edu.buaa.soft.polypet.api.service.input.InputSignal;
import cn.edu.buaa.soft.polypet.api.service.input.InputSource;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 只检查插件的组装和服务的线程转交；窗口要在真实的 JavaFX 线程上手动验收，这里不执行界面任务。 */
class PetWindowPluginTest {

    private static final InputSignal KEY_DOWN = new InputSignal(Device.KEYBOARD, Instant.EPOCH, 1);

    @TempDir
    private Path directory;

    private final FakeContext ctx = new FakeContext().with(CharacterPack.KEY, new FakePack());

    @Test
    void providesThePetAndAddsItsOwnMenuItem() {
        new PetWindowPlugin().apply(ctx.dataDir(directory), null);

        Pet pet = assertInstanceOf(Pet.class, ctx.provided.get(Pet.KEY));
        List<MenuItem> items = ((OrderedSlot<MenuItem>) pet.menu()).items();
        assertEquals(List.of("隐藏桌宠"), items.stream().map(MenuItem::label).toList());
        assertEquals(PetWindowPlugin.HIDE_ORDER, items.getFirst().order());
        assertFalse(pet.isShown(), "窗口要等界面任务执行后才打开");
    }

    @Test
    void withoutInputSourceDoesNotFollowInput() {
        new PetWindowPlugin().apply(ctx.dataDir(directory), null);

        assertTrue(ctx.listeners.isEmpty());
    }

    @Test
    void withInputSourceFollowsTapsAndLetsInputThroughWhileMenuIsClosed() {
        ctx.with(InputSource.KEY, new InputSource() { });
        new PetWindowPlugin().apply(ctx.dataDir(directory), new PetWindowConfig(1.5));

        assertTrue(ctx.listeners.keySet().containsAll(List.of("input/tap", "input/release", "input/filter")));
        Interceptor<InputSignal, Boolean> filter = ctx.listener("input/filter");
        assertEquals(Boolean.TRUE, filter.intercept(KEY_DOWN, () -> true));
        assertEquals(Boolean.FALSE, filter.intercept(KEY_DOWN, () -> false), "只观察，不改变后面的结果");
    }

    @Test
    void playChecksTheActionOnTheCallersThread() {
        new PetWindowPlugin().apply(ctx.dataDir(directory), null);
        Pet pet = (Pet) ctx.provided.get(Pet.KEY);
        int queued = ctx.uiQueue.size();

        assertThrows(IllegalArgumentException.class, () -> pet.play("dance"));
        assertThrows(IllegalArgumentException.class, () -> pet.play(null));
        assertEquals(queued, ctx.uiQueue.size());

        pet.play("wave");
        pet.show();
        pet.hide();
        assertEquals(queued + 3, ctx.uiQueue.size());
    }

    @Test
    void aLookWithOtherActionsIsRejectedOnTheCallersThread() {
        new PetWindowPlugin().apply(ctx.dataDir(directory), null);
        Pet pet = (Pet) ctx.provided.get(Pet.KEY);
        int queued = ctx.uiQueue.size();

        assertThrows(NullPointerException.class, () -> pet.changeAppearance(null));
        assertThrows(IllegalArgumentException.class, () -> pet.changeAppearance(new FakePack().add("dance", false, 100)));
        assertThrows(IllegalArgumentException.class, () -> pet.changeAppearance(new FakePack().add("wave", false, 100)));
        assertThrows(IllegalArgumentException.class,
                () -> pet.changeAppearance(new FakePack().add("wave", true, 100, 100, 100)));
        assertEquals(queued, ctx.uiQueue.size());
    }

    @Test
    void onlyOneLookAtATimeAndUndoAllowsTheNext() {
        new PetWindowPlugin().apply(ctx.dataDir(directory), null);
        Pet pet = (Pet) ctx.provided.get(Pet.KEY);
        int queued = ctx.uiQueue.size();

        Disposable first = pet.changeAppearance(new FakePack());
        var refused = assertThrows(IllegalStateException.class, () -> pet.changeAppearance(new FakePack()));
        assertTrue(refused.getMessage().contains("已经换了外观"), refused.getMessage());
        assertEquals(queued + 1, ctx.uiQueue.size());

        first.dispose();
        first.dispose();
        assertEquals(queued + 2, ctx.uiQueue.size(), "重复撤销只恢复一次");
        pet.changeAppearance(new FakePack());
        assertEquals(queued + 3, ctx.uiQueue.size());
    }

    @Test
    void slotsStayTheSameForTheLifetimeOfTheService() {
        new PetWindowPlugin().apply(ctx.dataDir(directory), null);
        Pet pet = (Pet) ctx.provided.get(Pet.KEY);

        assertSame(pet.hud(), pet.hud());
        assertSame(pet.menu(), pet.menu());
    }

    @Test
    void unloadWithdrawsTheServiceAndStopsFollowingInput() {
        ctx.with(InputSource.KEY, new InputSource() { });
        new PetWindowPlugin().apply(ctx.dataDir(directory), null);
        Pet pet = (Pet) ctx.provided.get(Pet.KEY);

        ctx.close();

        assertTrue(ctx.provided.isEmpty());
        assertTrue(ctx.listeners.isEmpty());
        assertEquals(List.of(), ((OrderedSlot<MenuItem>) pet.menu()).items());
    }
}
