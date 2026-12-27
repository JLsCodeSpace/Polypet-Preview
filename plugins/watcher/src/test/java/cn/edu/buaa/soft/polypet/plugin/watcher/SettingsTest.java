package cn.edu.buaa.soft.polypet.plugin.watcher;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.net.URI;
import java.net.http.*;
import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {
    @TempDir Path dir;
    @Test void persistedSwitchesAndInvalidFile() throws Exception {
        var store=new SettingsStore();
        store.load(dir);
        var custom=new WatcherSettings(false,true,true,false,true,false,true,false,true,true,false,false,15,false,
                WatcherSettings.Mode.BUBBLE,45);
        store.save(custom);
        var second=new SettingsStore();
        second.load(dir);
        assertEquals(custom,second.get());
        assertFalse(custom.allow("web-oj-123","Accoding · 1"));
        assertTrue(custom.allow("web-oj-123","洛谷 · B1"));
        assertFalse(custom.notifyFor(TaskManager.State.ERROR));
        assertTrue(custom.notifyFor(TaskManager.State.SUCCESS));
        var file = dir.resolve("watcher.json");
        var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        var old = (tools.jackson.databind.node.ObjectNode) mapper.readTree(Files.readAllBytes(file));
        assertEquals("BUBBLE",old.get("mode").asString());
        old.remove("mode");
        old.remove("stallSeconds");
        old.remove("reactions");
        Files.write(file, mapper.writeValueAsBytes(old));
        second.load(dir);
        assertEquals("", second.warning());
        assertTrue(second.get().reactions());
        assertEquals(WatcherSettings.Mode.PANEL,second.get().mode());
        assertEquals(0,second.get().stallSeconds());
        assertFalse(second.get().downloads());
        assertFalse(second.get().failure());
        assertEquals(15, second.get().delay());
        Files.writeString(dir.resolve("watcher.json"),"bad");
        second.load(dir);
        assertFalse(second.warning().isEmpty());
        assertEquals(WatcherSettings.defaults(),second.get());
    }

    @Test void authenticatedHeartbeat() throws Exception {
        var bridge=new DownloadBridge("abc",(i,d)->{},(i,c)->{},(i,p)->{});
        var server=bridge.start(0);
        try (var client=HttpClient.newHttpClient()) {
            var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/watch/settings"))
                    .POST(HttpRequest.BodyPublishers.noBody()).header("X-Pet-Browser","Edge").header("X-Pet-Sites","11");
            assertEquals(403,client.send(request.build(),HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals("等待浏览器连接",bridge.settings().connection());
            var response=client.send(request.header("Authorization","Bearer abc").build(),HttpResponse.BodyHandlers.ofString());
            assertEquals(200,response.statusCode());
            assertTrue(response.body().contains("downloads"));
            assertFalse(response.body().contains("sound"));
            assertTrue(bridge.settings().connection().contains("Edge"));
            bridge.settings().sync("offline","");
            assertEquals("等待浏览器连接",bridge.settings().connection());
        } finally { server.stop(0); }
    }
}
