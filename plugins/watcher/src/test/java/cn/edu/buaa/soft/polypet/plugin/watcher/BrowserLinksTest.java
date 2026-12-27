package cn.edu.buaa.soft.polypet.plugin.watcher;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;

class BrowserLinksTest {
    @Test void onlyOriginalSessionCanConsumeAndConfirmOnce() throws Exception {
        var links = new BrowserLinks();
        var answers = new ArrayList<String>();
        String a = "a".repeat(32), b = "b".repeat(32);
        links.remember("bad","web-5");
        assertFalse(links.known("web-5"));
        links.remember(a,"web-5");
        links.open("web-5",answers::add);
        assertEquals("",links.poll(b,0));
        var ticket = links.poll(a,0).split(" ");
        assertEquals("web-5",ticket[1]);
        assertEquals("",links.poll(a,0));
        links.acknowledge(b,ticket[0],true);
        assertTrue(answers.isEmpty());
        links.acknowledge(a,ticket[0],true);
        links.acknowledge(a,ticket[0],true);
        assertEquals(1,answers.size());
        links.open("web-5",answers::add);
        links.expire(System.nanoTime()+7_000_000_000L);
        assertEquals(2,answers.size());
        links.close();
        assertFalse(links.known("web-5"));
    }
}
