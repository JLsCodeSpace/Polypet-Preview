package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import org.junit.jupiter.api.Test;
import java.util.*;
import static cn.edu.buaa.soft.polypet.plugin.petoverlay.LayoutEngine.*;
import static org.junit.jupiter.api.Assertions.*;

class LayoutEngineTest {
    private final LayoutEngine engine = new LayoutEngine();
    private final Rect screen = new Rect(0,0,1706.67,1018.67);
    private final Rect pet = new Rect(1174,734.7,192,208);
    private final Rect focus = new Rect(624,182,458.7,484);
    private final Rect pause = new Rect(937.33,567.33,120,32.67);
    private final Rect end = new Rect(770,567.33,159.33,32.67);

    private Item item(long id, double w, double h, Rect previous) {
        return new Item(id, new Size(w,h), null, new Size(105,34), 1,false,false,null,previous);
    }

    @Test void reproduceDecember22ThenMoveLeft() {
        Rect watch = new Rect(1086,533.3,368,195.3);
        Rect oldNote = new Rect(1104,470.7,332,254);
        assertEquals(191.4, oldNote.bottom() - watch.y(), .01);
        assertTrue(watch.move(-200,0).contains(pause));
        assertTrue(watch.move(-200,0).intersects(end,0));
        for (double offset : new double[]{0,-200}) {
            var requests = List.of(item(1,332,254,oldNote.move(offset,0)),
                    item(2,368,195.3,watch.move(offset,0)),item(3,92,32,null));
            var result = engine.plan(pet.move(offset,0), screen, List.of(focus), requests);
            verify(screen, List.of(pet.move(offset,0),focus,pause,end),result);
            assertTrue(result.values().stream().allMatch(p -> p.mode()==Mode.FULL));
        }
    }

    @Test void pinnedFoldAndRecovery() {
        Rect area = new Rect(-400,0,390,280);
        Rect body = new Rect(-200,100,170,160);
        var card = new Item(1,new Size(330,220),null,new Size(100,34),5,false,false,
                new Rect(500,700,330,220),null);
        assertEquals(Mode.WAIT,engine.plan(body,area,List.of(area),List.of(card)).get(1L).mode());
        var p = engine.plan(body,area,List.of(),List.of(card)).get(1L);
        assertEquals(Mode.FOLDED,p.mode());
        assertTrue(area.contains(p.bounds()));
        assertEquals(card.fixed(),engine.plan(pet,screen,List.of(),List.of(card)).get(1L).bounds());
        var manual = new Item(1,card.full(),null,card.fold(),5,false,true,null,null);
        assertEquals(Reason.USER,engine.plan(pet,screen,List.of(),List.of(manual)).get(1L).reason());
    }

    @Test void emptyInvalidAndSmallMotion() {
        assertTrue(engine.plan(pet, screen,List.of(),List.of()).isEmpty());
        for (double n : new double[]{0,-1,Double.NaN,Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class,() -> new Size(n,12));
        assertThrows(IllegalArgumentException.class,() -> new Rect(Double.NaN,0,1,1));
        var old = new Rect(1400,500,260,100);
        assertEquals(old,engine.plan(pet.move(-2,1),screen,List.of(),
                List.of(item(1,260,100,old))).get(1L).bounds());
    }

    @Test void shrinkThenRecoverAcrossScreensAndPreferActiveCard() {
        var active=new Item(1,new Size(340,250),new Size(230,180),new Size(120,34),2,true,false,null,null);
        var low=item(2,220,175,null);
        var narrow=new Rect(-300,-200,270,204);
        var result=engine.plan(pet,narrow,List.of(),List.of(low,active));
        assertEquals(Mode.REDUCED,result.get(1L).mode());
        assertEquals(Mode.WAIT,result.get(2L).mode());
        assertTrue(narrow.contains(result.get(1L).bounds()));
        assertEquals(Mode.FULL,engine.plan(pet,screen,List.of(),List.of(active)).get(1L).mode());
        var tiny=new Rect(0,0,40,20);
        assertEquals(Mode.WAIT,engine.plan(pet,tiny,List.of(),List.of(active)).get(1L).mode());
    }

    @Test void seededDesktopSamples() {
        long seed=20261222L;
        Random random = new Random(seed);
        for (int sample=0;sample<1000;sample++) {
            Rect area=new Rect(-1500,-240,120+random.nextInt(2000),100+random.nextInt(1000));
            Rect body=randomRect(random,area);
            var obstacles=List.of(randomRect(random,area),randomRect(random,area));
            var items=new ArrayList<Item>();
            for (int i=0;i<8;i++) items.add(item(i,50+random.nextInt(480),25+random.nextInt(430),null));
            try {
                var plan=engine.plan(body,area,obstacles,items);
                assertEquals(plan,engine.plan(body,area,obstacles,items));
                verify(area,List.of(body,obstacles.getFirst(),obstacles.getLast()),plan);
            } catch (AssertionError ex) {
                throw new AssertionError("seed="+seed+" sample="+sample+" "+area+" "+body+" "+obstacles+" "+items,ex);
            }
        }
    }

    private Rect randomRect(Random r,Rect area) {
        return new Rect(area.x()+r.nextInt((int)area.width()),area.y()+r.nextInt((int)area.height()),
                30+r.nextInt(400),40+r.nextInt(320));
    }

    private void verify(Rect area, List<Rect> excluded, Map<Long, Placement> results) {
        var used = new ArrayList<>(excluded);
        for (var p : results.values()) {
            if (p.mode()==Mode.WAIT) { assertNull(p.bounds()); continue; }
            assertTrue(area.contains(p.bounds()));
            for (var r : used) assertFalse(r.intersects(p.bounds(),0));
            used.add(p.bounds());
        }
    }
}
