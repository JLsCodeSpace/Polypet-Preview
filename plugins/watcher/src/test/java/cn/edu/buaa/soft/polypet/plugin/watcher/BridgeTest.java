package cn.edu.buaa.soft.polypet.plugin.watcher;

import org.junit.jupiter.api.Test;
import java.net.URI;
import java.net.http.*;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class BridgeTest {
    @Test void forwardsOnlyPairedClicksWithoutBlockingHeartbeats() throws Exception {
        var bridge=new DownloadBridge("test",(id,d)->{},(id,t)->{},(id,p)->{});
        var server=bridge.start(0);
        var port=server.getAddress().getPort();
        String url="http://127.0.0.1:"+port+"/watch";
        try (var http=HttpClient.newHttpClient()) {
            var builder=HttpRequest.newBuilder().header("Authorization","Bearer test")
                    .timeout(java.time.Duration.ofSeconds(4)).header("X-Pet-Client","a".repeat(32));
            String event="""
                    {"id":"abc","name":"demo.zip","state":"COMPLETE","received":8,"total":8}
                    """;
            var send=builder.uri(URI.create(url)).POST(HttpRequest.BodyPublishers.ofString(event)).build();
            assertEquals(204,http.send(send,HttpResponse.BodyHandlers.discarding()).statusCode());
            assertTrue(bridge.links().known("dl-abc"));
            assertEquals(400,post(http,port,"/next","test",""));
            assertEquals(403,post(http,port,"/next","other",""));
            var poll=builder.uri(URI.create(url+"/next")).POST(HttpRequest.BodyPublishers.noBody()).build();
            var reply=http.sendAsync(poll,HttpResponse.BodyHandlers.ofString());
            assertEquals(204,post(http,port,"/pair","test",""));
            var result=new java.util.concurrent.CompletableFuture<String>();
            bridge.links().open("dl-abc",result::complete);
            String[] parts=reply.get().body().split(" ");
            assertEquals("dl-abc",parts[1]);
            var ack=builder.uri(URI.create(url+"/ack")).header("X-Pet-Ticket",parts[0])
                    .header("X-Pet-Found","true").build();
            assertEquals(204,http.send(ack,HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals("已定位来源",result.getNow(null));
        } finally { bridge.links().close(); server.stop(0); }
    }

    @Test void acceptsOnlyPairedValidEvents() throws Exception {
        var tasks = new ArrayList<CommandTask>();
        var events = new ArrayList<Download>();
        var server = new DownloadBridge("test", (id,d) -> events.add(d), (id,c) -> tasks.add(c), (id,p) -> {}).start(0);
        int port = server.getAddress().getPort();
        String valid = """
                {"name":"桌宠.zip","received":50,"total":100,"state":"ACTIVE"}
                """;
        try (var client = HttpClient.newHttpClient()) {
            assertEquals(403, post(client, port, "", "wrong", valid));
            assertEquals(204, post(client, port, "/pair", "test", ""));
            for (String invalid : new String[]{"", "null", "{}", valid.replace("50", "-1"),
                    valid.replace("桌宠", "C:/secret"), valid.replace("ACTIVE", "UNKNOWN")}) {
                assertEquals(400, post(client, port, "", "test", invalid));
            }
            assertEquals(413, post(client, port, "", "test", "x".repeat(4097)));
            for (int i=0; i<3; i++) assertEquals(204, post(client, port, "", "test", valid));
            assertEquals(3, events.size());
            String done = """
                    {"name":"pip install demo","phase":"SUCCESS","seconds":2,"code":0}
                    """;
            assertEquals(403, post(client, port, "/command", "wrong", done));
            assertEquals(400, post(client, port, "/command", "test", done.replace("SUCCESS", "FAILED")));
            assertEquals(204, post(client, port, "/command", "test", done));
            String page = """
                    {"id":"x-1","name":"OJ","text":"Accepted","status":"CHANGED"}
                    """;
            assertEquals(204,post(client,port,"/page","test",page));
            assertEquals(400,post(client,port,"/page","test",page.replace("x-1","/invalid")));
            assertEquals(1, tasks.size());
            assertTrue(tasks.getFirst().summary().contains("执行成功"));
            assertEquals(.5, events.getFirst().progress());
        } finally {
            server.stop(0);
        }
        new DownloadBridge("test", (id,d) -> events.add(d), (id,c) -> tasks.add(c), (id,p) -> {}).start(port).stop(0);
    }

    private int post(HttpClient client, int port, String suffix, String token, String body) throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/watch" + suffix))
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test void handlesUnknownLengthAndCompletion() {
        assertEquals(-1, new Download("a", 20, -1, Download.State.ACTIVE).progress());
        assertEquals(1, new Download("a", 0, 0, Download.State.COMPLETE).progress());
        assertThrows(IllegalArgumentException.class, () -> new Download("", 0, 1, Download.State.ACTIVE));
    }
}
