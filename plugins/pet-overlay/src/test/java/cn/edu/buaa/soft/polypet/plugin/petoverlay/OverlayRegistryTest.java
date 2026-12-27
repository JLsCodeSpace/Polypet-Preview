package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.Logger;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static cn.edu.buaa.soft.polypet.api.service.overlay.OverlayState.*;

class OverlayRegistryTest {
    private final AtomicLong time = new AtomicLong();
    private int errors;
    private final Logger logger = new Logger() {
        public void info(String s) {}
        public void warn(String s) {}
        public void warn(String s,Throwable e) {}
        public void error(String s,Throwable e) { errors++; }
    };
    private final OverlayRegistry registry = new OverlayRegistry(()->{}, logger, time::get);
    private final OverlayStatus status = new OverlayStatus("运行",-1,null);

    @Test void isolateAndReplace() {
        var ui = new ArrayDeque<Runnable>();
        var first = registry.open("a", ui::add);
        var second = registry.open("b", ui::add);
        var other = second.showStatus("timer",status);
        var a = first.showStatus("timer",status);
        var callbacks = new AtomicInteger();
        a.onStateChanged(s -> callbacks.incrementAndGet());
        var b = first.showStatus("timer",status);
        a.dispose(); a.dispose(); a.update(status);
        ui.forEach(Runnable::run);
        assertEquals(0,callbacks.get());
        assertEquals(DISPOSED,a.state());
        assertEquals(2,registry.snapshot().size());
        for (int i=0;i<500;i++) b.update(new OverlayStatus("值"+i,i/500.0,null));
        assertEquals("值499",((OverlayStatus)((OverlayEntry)b).value()).text());
        first.dispose();
        assertNull(((OverlayEntry)b).value());
        assertEquals(PENDING,other.state());
        var restarted = registry.open("a",ui::add).showStatus("timer",status);
        first.dispose();
        assertEquals(PENDING,restarted.state());
        registry.close();
        assertTrue(registry.snapshot().isEmpty());
        assertEquals(DISPOSED,first.showStatus("x",status).state());
    }

    @Test void oneFailureDoesNotCloseTheRest() {
        var owner=registry.open("a",Runnable::run);
        var ok=owner.showStatus("ok",status);
        var bad=owner.showStatus("bad",status);
        bad.onStateChanged(s->{throw new IllegalStateException();});
        assertEquals(1,errors);
        assertEquals(DISPOSED,bad.state());
        assertEquals(PENDING,ok.state());
        assertThrows(IllegalArgumentException.class,()->owner.showStatus(" ",status));
        assertThrows(IllegalArgumentException.class,()->new OverlayStatus("x",Double.NaN,null));
    }

    @Test void missingPetHasNoSideEffects() {
        var ctx=(cn.edu.buaa.soft.polypet.api.Context)java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),new Class[]{cn.edu.buaa.soft.polypet.api.Context.class},
                (o,method,args)->{
                    if (method.getName().equals("get")) throw new NoSuchElementException("pet");
                    throw new AssertionError(method.getName());
                });
        assertThrows(NoSuchElementException.class,()->new PetOverlayPlugin().apply(ctx,null));
    }

    @Test void queuedFactoryAndListenerCannotRunAfterReplacement() {
        var work=new ArrayDeque<Runnable>();
        var a=registry.open("one",work::add);
        var b=registry.open("one",work::add);
        var spec=new CardSpec("旧卡片",()->{throw new AssertionError("过期工厂");},1,true);
        var old=(OverlayEntry)a.showCard("id",spec);
        old.dispatch(spec.factory()::get);
        old.onStateChanged(state->{throw new AssertionError("过期回调");});
        var next=a.showCard("id",spec);
        var other=b.showCard("id",spec);
        a.dispose();
        old.dispose();
        work.forEach(Runnable::run);
        assertNull(old.value());
        assertEquals(DISPOSED,next.state());
        assertEquals(List.of(other),registry.snapshot());
        b.dispose();
        assertTrue(registry.snapshot().isEmpty());
    }

    @Test void priorityPreemptionAndHiddenTimeDoNotConsumeTimeout() {
        var a=registry.open("one",Runnable::run);
        var ok=(OverlayEntry)a.showNotice("ok",notice(""));
        ok.transition(VISIBLE);
        registry.tick(null);
        time.addAndGet(350);
        var error=a.showNotice("error",new Notice("错误","",Notice.Level.ERROR,List.of(),Duration.ofSeconds(2),""));
        assertSame(error,registry.nextNotice());
        ok.transition(PENDING);
        registry.tick(null);
        time.addAndGet(8500);
        error.dispose();
        assertSame(ok,registry.nextNotice());
        ok.transition(VISIBLE);
        assertEquals(2650,registry.tick(null));
    }

    private Notice notice(String merge) {
        return new Notice("测试","", Notice.Level.SUCCESS,List.of(),Duration.ofSeconds(3),merge);
    }

    @Test void timeStartsAtPresentationAndPausesWhileHovered() {
        var owner = registry.open("a",Runnable::run);
        owner.showNotice("first",notice("same"));
        var e=(OverlayEntry)owner.showNotice("second",notice("same"));
        assertEquals(2,e.merged());
        time.set(12_000);
        assertEquals(18_000,registry.tick(null));
        e.transition(VISIBLE);
        assertEquals(3000,registry.tick(null));
        time.addAndGet(1000);
        registry.tick(e);
        time.addAndGet(8000);
        assertEquals(2000,registry.tick(null));
        time.addAndGet(2000);
        registry.tick(null);
        assertEquals(DISPOSED,e.state());
    }

    @Test void boundedQueueWithIndependentStatus() {
        var owner=registry.open("owner",Runnable::run);
        var statusHandle=owner.showStatus("timer",status);
        for (int i=0;i<70;i++) owner.showNotice("n"+i,notice(""));
        assertEquals(33,registry.snapshot().size());
        time.addAndGet(30_000);
        registry.tick(null);
        assertEquals(List.of(statusHandle),registry.snapshot());
    }
}
