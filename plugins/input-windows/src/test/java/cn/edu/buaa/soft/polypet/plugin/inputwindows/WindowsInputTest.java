package cn.edu.buaa.soft.polypet.plugin.inputwindows;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.service.input.*;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

class WindowsInputTest {
    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    void installsAndRemovesNativeHooksTwice() {
        var effects = new ArrayDeque<cn.edu.buaa.soft.polypet.api.Disposable>();
        var ctx = (Context) Proxy.newProxyInstance(Context.class.getClassLoader(), new Class<?>[]{Context.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "effect" -> {
                        var cleanup = ((cn.edu.buaa.soft.polypet.api.EffectBody) args[0]).run();
                        effects.push(cleanup);
                        yield cleanup;
                    }
                    case "waterfall" -> false;
                    case "provide" -> (cn.edu.buaa.soft.polypet.api.Disposable) () -> {};
                    default -> throw new AssertionError(method);
                });
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                new WindowsInput().apply(ctx, null);
                assertEquals(2, effects.size());
            } finally {
                while (!effects.isEmpty()) effects.pop().dispose();
            }
        }
    }

    @Test
    void ignoresRepeatsAndPairsOnlyAcceptedPressesAcrossDevices() {
        var state = new InputDispatcher.PressState();
        var open = new AtomicBoolean(true);
        var filters = new ArrayList<Integer>();
        var emitted = new ArrayList<String>();
        var ctx = (Context) Proxy.newProxyInstance(Context.class.getClassLoader(), new Class<?>[]{Context.class},
                (proxy, method, args) -> {
                    var signal = (InputSignal) args[1];
                    if (method.getName().equals("waterfall")) {
                        filters.add(signal.held());
                        return filters.size() != 2;
                    }
                    assertEquals("emitIf", method.getName());
                    if (!((BooleanSupplier) args[2]).getAsBoolean()) return false;
                    emitted.add((args[0] == InputSource.TAP ? "+" : "-") + signal.held());
                    return true;
                });
        for (int transition : new int[]{1, 1, 2, 2, -2, 256, -1, -256, -1}) {
            int slot = Math.abs(transition);
            state.deliver(ctx, new InputDispatcher.Edge(slot, slot >= 256 ? Device.MOUSE : Device.KEYBOARD,
                    transition > 0, Instant.EPOCH), open::get);
        }
        // 撤销发生在已放行按下与配对松开之间，松开也必须经过发布边界。
        state.deliver(ctx, new InputDispatcher.Edge(0, Device.KEYBOARD, true, Instant.EPOCH), open::get);
        open.set(false);
        state.deliver(ctx, new InputDispatcher.Edge(0, Device.KEYBOARD, false, Instant.EPOCH), open::get);
        assertEquals(List.of(1, 2, 2, 1), filters);
        assertEquals(List.of("+1", "+2", "-1", "-0", "+1"), emitted);
    }
}
