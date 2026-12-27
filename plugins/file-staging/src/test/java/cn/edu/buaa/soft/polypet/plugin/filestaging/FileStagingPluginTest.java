package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FileStagingPluginTest {
    @Test
    void missingPetDoesNotLeavePartialRegistrations() {
        var missing = new IllegalStateException("缺少 pet 服务");
        Context context = (Context) Proxy.newProxyInstance(Context.class.getClassLoader(),
                new Class<?>[]{Context.class}, (proxy, method, arguments) -> {
                    assertEquals("get", method.getName());
                    assertEquals(Pet.KEY, arguments[0]);
                    throw missing;
                });

        assertSame(missing, assertThrows(IllegalStateException.class,
                () -> new FileStagingPlugin().apply(context, null)));
    }
}
