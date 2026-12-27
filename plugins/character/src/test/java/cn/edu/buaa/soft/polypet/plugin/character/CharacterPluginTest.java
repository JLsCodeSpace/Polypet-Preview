package cn.edu.buaa.soft.polypet.plugin.character;

import cn.edu.buaa.soft.polypet.api.BailKey;
import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.EffectBody;
import cn.edu.buaa.soft.polypet.api.EventKey;
import cn.edu.buaa.soft.polypet.api.Interceptor;
import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import cn.edu.buaa.soft.polypet.api.WaterfallKey;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CharacterPluginTest {

    private final ProvidingContext ctx = new ProvidingContext();

    @Test
    void providesTheConfiguredPack() throws IOException {
        new CharacterPlugin().apply(ctx, new CharacterConfig(null));

        CharacterPack pack = assertInstanceOf(CharacterPack.class, ctx.provided.get(CharacterPack.KEY));
        assertEquals("士小信", pack.displayName());
    }

    @Test
    void eachCharacterAlsoProvidesItsOwnService() throws IOException {
        new CharacterPlugin().apply(ctx, new CharacterConfig("ruan-xiao-miao"));

        assertEquals(Set.of(CharacterPack.KEY, CharacterPack.keyOf("ruan-xiao-miao")), ctx.provided.keySet());
        assertSame(ctx.provided.get(CharacterPack.KEY), ctx.provided.get(CharacterPack.keyOf("ruan-xiao-miao")));
    }

    @Test
    void missingConfigFallsBackToTheDefaultPack() throws IOException {
        new CharacterPlugin().apply(ctx, null);

        assertTrue(ctx.provided.containsKey(CharacterPack.KEY));
    }

    @Test
    void unknownPackFailsApplyWithoutProvidingAnything() {
        IOException failure = assertThrows(IOException.class,
                () -> new CharacterPlugin().apply(ctx, new CharacterConfig("no-such-pack")));

        assertTrue(failure.getMessage().contains("找不到角色包 no-such-pack"), failure.getMessage());
        assertTrue(ctx.provided.isEmpty());
    }

    /** 只支持 {@code provide} 和日志的 Context；本插件不使用其余方法，调用即视为测试失败。 */
    private static final class ProvidingContext implements Context {

        private final Map<ServiceKey<?>, Object> provided = new HashMap<>();

        @Override
        public <T> Disposable provide(ServiceKey<T> key, T service) {
            provided.put(key, service);
            return () -> provided.remove(key);
        }

        @Override
        public Logger logger() {
            return new Logger() {
                @Override
                public void info(String message) {
                }

                @Override
                public void warn(String message) {
                }

                @Override
                public void warn(String message, Throwable error) {
                }

                @Override
                public void error(String message, Throwable error) {
                }
            };
        }

        @Override
        public <T> T get(ServiceKey<T> key) {
            throw unexpected();
        }

        @Override
        public <T> Optional<T> find(ServiceKey<T> key) {
            throw unexpected();
        }

        @Override
        public Disposable effect(EffectBody body) {
            throw unexpected();
        }

        @Override
        public <D extends Disposable> D track(D disposable) {
            throw unexpected();
        }

        @Override
        public <C> Disposable plugin(Plugin<C> child, C config) {
            throw unexpected();
        }

        @Override
        public <P> Disposable on(EventKey<P> key, Consumer<P> listener) {
            throw unexpected();
        }

        @Override
        public <P> void emit(EventKey<P> key, P payload) {
            throw unexpected();
        }

        @Override
        public <P> boolean emitIf(EventKey<P> key, P payload, BooleanSupplier condition) {
            throw unexpected();
        }

        @Override
        public <P, R> Disposable on(BailKey<P, R> key, Function<P, R> listener) {
            throw unexpected();
        }

        @Override
        public <P, R> R bail(BailKey<P, R> key, P payload) {
            throw unexpected();
        }

        @Override
        public <P, R> Disposable on(WaterfallKey<P, R> key, Interceptor<P, R> listener) {
            throw unexpected();
        }

        @Override
        public <P, R> R waterfall(WaterfallKey<P, R> key, P payload, Supplier<R> last) {
            throw unexpected();
        }

        @Override
        public Path dataDir() {
            throw unexpected();
        }

        @Override
        public Disposable setTimeout(Duration delay, Runnable task) {
            throw unexpected();
        }

        @Override
        public Disposable setInterval(Duration period, Runnable task) {
            throw unexpected();
        }

        @Override
        public void ui(Runnable action) {
            throw unexpected();
        }

        private static UnsupportedOperationException unexpected() {
            return new UnsupportedOperationException("角色包插件不应调用这个方法");
        }
    }
}
