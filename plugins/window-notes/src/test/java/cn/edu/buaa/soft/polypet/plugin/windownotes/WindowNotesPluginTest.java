package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class WindowNotesPluginTest {
    @Test
    void missingRequiredServiceMakesNoRegistrations() {
        var missing = new IllegalStateException("缺少 pet 服务");
        Context context = (Context) Proxy.newProxyInstance(Context.class.getClassLoader(),
                new Class<?>[]{Context.class}, (proxy, method, args) -> {
                    assertEquals("get", method.getName());
                    assertEquals(Pet.KEY, args[0]);
                    throw missing;
                });
        assertSame(missing, assertThrows(IllegalStateException.class, () -> new WindowNotesPlugin().apply(context, null)));
    }

    @Test
    void manifestDeclaresOnlyPetAndIndependentEntryPoint() throws IOException {
        try (var input = WindowNotesPlugin.class.getResourceAsStream("/plugin.json")) {
            assertNotNull(input);
            var root = JsonMapper.builder().build().readTree(input);
            var plugin = root.path("plugins").get(0);
            assertEquals("window-notes", root.path("package").asString());
            assertEquals("window-notes", plugin.path("id").asString());
            assertEquals(WindowNotesPlugin.class.getName(), plugin.path("entry").asString());
            assertEquals(1, plugin.path("inject").size());
            assertEquals(Pet.KEY.name(), plugin.path("inject").get(0).asString());
            assertFalse(plugin.path("essential").asBoolean(false));
        }
    }
}
