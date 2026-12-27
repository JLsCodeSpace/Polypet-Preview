package cn.edu.buaa.soft.polypet.plugin.neon;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.character.*;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** 插件开关就是外观开关：开启换成实时绘制并加菜单，停用全部撤销，失败时不留下菜单。 */
class NeonPluginTest {
    private final List<Disposable> cleanup = new ArrayList<>();
    private final List<CharacterPack> looks = new ArrayList<>();
    private final List<String> menu = new ArrayList<>();
    private final Set<String> requested = new TreeSet<>();
    private boolean refuse;

    private final Pet pet = fake(Pet.class, (self, method, args) -> switch (method.getName()) {
        case "changeAppearance" -> {
            if (refuse) throw new IllegalStateException("桌宠已经换了外观");
            looks.add((CharacterPack) args[0]);
            yield (Disposable) () -> looks.remove(args[0]);
        }
        case "menu" -> (Slot<MenuItem>) item -> {
            menu.add(item.label());
            return () -> menu.remove(item.label());
        };
        default -> throw new AssertionError(method);
    });
    private final CharacterPack original = fake(CharacterPack.class, (self, method, args) -> {
        assertEquals("displayName", method.getName());
        return "士小信";
    });
    private final Context ctx = fake(Context.class, (self, method, args) -> switch (method.getName()) {
        case "get" -> {
            requested.add(((ServiceKey<?>) args[0]).name());
            yield Pet.KEY.equals(args[0]) ? pet : original;
        }
        case "track" -> {
            cleanup.add((Disposable) args[0]);
            yield args[0];
        }
        case "effect" -> {
            cleanup.add(((EffectBody) args[0]).run());
            yield cleanup.getLast();
        }
        case "ui" -> {
            ((Runnable) args[0]).run();
            yield null;
        }
        default -> throw new AssertionError(method);
    });

    @Test void enablingShowsNeonAndDisablingRestoresTheOriginal() throws Exception {
        for (int round = 0; round < 2; round++) {
            new NeonPlugin().apply(ctx, null);
            assertEquals(1, looks.size());
            assertInstanceOf(RealtimeCharacterPack.class, looks.getFirst());
            assertEquals(List.of("Neon 动作"), menu);

            while (!cleanup.isEmpty()) cleanup.removeLast().dispose();
            assertTrue(looks.isEmpty());
            assertTrue(menu.isEmpty());
        }
    }

    @Test void refusedAppearanceLeavesNothingBehind() {
        refuse = true;
        assertThrows(IllegalStateException.class, () -> new NeonPlugin().apply(ctx, null));
        assertTrue(cleanup.isEmpty());
        assertTrue(menu.isEmpty());
    }

    @Test void manifestInjectsExactlyTheServicesInUse() throws Exception {
        new NeonPlugin().apply(ctx, null);
        var declared = new TreeSet<String>();
        try (var json = NeonPlugin.class.getResourceAsStream("/plugin.json")) {
            var plugins = JsonMapper.builder().build().readTree(json).get("plugins");
            assertEquals(1, plugins.size());
            assertEquals(NeonPlugin.class.getName(), plugins.get(0).get("entry").asString());
            plugins.get(0).get("inject").forEach(service -> declared.add(service.asString()));
        }
        assertEquals(declared, requested);
    }

    private static <T> T fake(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
