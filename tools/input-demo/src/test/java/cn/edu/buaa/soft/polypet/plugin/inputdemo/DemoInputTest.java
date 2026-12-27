package cn.edu.buaa.soft.polypet.plugin.inputdemo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.service.input.InputSignal;
import cn.edu.buaa.soft.polypet.api.service.input.InputSource;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DemoInputTest {

    private final List<String> events = new ArrayList<>();
    private final Deque<Runnable> releases = new ArrayDeque<>();
    private boolean accepted = true;
    private Runnable beat;
    private Duration period;
    private Duration hold;

    @BeforeEach
    void start() {
        new DemoInput().apply((Context) Proxy.newProxyInstance(Context.class.getClassLoader(),
                new Class<?>[]{Context.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "provide" -> assertEquals(InputSource.KEY, args[0]);
                        case "setInterval" -> {
                            period = (Duration) args[0];
                            beat = (Runnable) args[1];
                        }
                        case "setTimeout" -> {
                            hold = (Duration) args[0];
                            releases.add((Runnable) args[1]);
                        }
                        case "waterfall" -> {
                            return accepted;
                        }
                        case "emit" -> events.add((args[0] == InputSource.TAP ? "+" : "-")
                                + ((InputSignal) args[1]).held());
                        default -> throw new AssertionError(method);
                    }
                    return (Disposable) () -> { };
                }), null);
    }

    @Test
    void holdsEachTapForAWhileBeforeReleasing() {
        beat.run();

        assertEquals(List.of("+1"), events, "松开不能和按下同时发出，否则看不到拍下的画面");
        assertTrue(hold.isPositive() && hold.compareTo(period) < 0, "要在下一次按下之前松开");
        releases.remove().run();
        assertEquals(List.of("+1", "-0"), events);
    }

    @Test
    void filteredTapsAreNeitherSentNorReleased() {
        accepted = false;
        beat.run();

        assertTrue(events.isEmpty());
        assertTrue(releases.isEmpty());
    }
}
