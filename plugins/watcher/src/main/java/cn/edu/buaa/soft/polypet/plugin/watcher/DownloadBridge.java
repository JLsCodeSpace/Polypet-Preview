package cn.edu.buaa.soft.polypet.plugin.watcher;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;

import java.util.function.BiConsumer;

/** 适配器：隔离浏览器和命令行通信，界面只接触校验后的快照。 */
final class DownloadBridge {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final String token;
    private final SettingsStore store = new SettingsStore();
    private final BrowserLinks links = new BrowserLinks();
    BrowserLinks links() { return links; }
    SettingsStore settings() { return store; }
    private final BiConsumer<String, Download> sink;

    private final BiConsumer<String, CommandTask> commands;

    private final BiConsumer<String, PageTask> pages;

    DownloadBridge(String token, BiConsumer<String, Download> sink, BiConsumer<String, CommandTask> commands,
                   BiConsumer<String, PageTask> pages) {
        this.pages = pages;
        this.commands = commands;
        this.token = token;
        this.sink = sink;
    }

    HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 8);
        server.createContext("/watch", this::handle);
        server.setExecutor(Thread::startVirtualThread);
        server.start();
        return server;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            int code = status(exchange);
            if (code == 202) {
                String client = exchange.getRequestHeaders().getFirst("X-Pet-Client");
                String next;
                try { next = links.poll(client, 18000); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); return; }
                var data = next.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                exchange.getResponseHeaders().set("Cache-Control","no-store");
                exchange.sendResponseHeaders(200, data.length);
                exchange.getResponseBody().write(data);
            } else if (code == 200) {
                var headers = exchange.getRequestHeaders();
                byte[] data = store.sync(headers.getFirst("X-Pet-Browser"),headers.getFirst("X-Pet-Sites"));
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.getResponseHeaders().set("Cache-Control","no-store");
                exchange.sendResponseHeaders(200,data.length);
                exchange.getResponseBody().write(data);
            } else exchange.sendResponseHeaders(code, -1);
        }
    }

    private int status(HttpExchange request) throws IOException {
        if (!"POST".equals(request.getRequestMethod())) return 405;
        if (!("Bearer " + token).equals(request.getRequestHeaders().getFirst("Authorization"))) return 403;
        String path = request.getRequestURI().getPath();
        var headers = request.getRequestHeaders();
        String client = headers.getFirst("X-Pet-Client");
        if ("/watch/next".equals(path) || "/watch/ack".equals(path)) {
            if (client == null || !client.matches("[a-f0-9]{32}")) return 400;
            if ("/watch/next".equals(path)) return 202;
            links.acknowledge(client,headers.getFirst("X-Pet-Ticket"),"true".equals(headers.getFirst("X-Pet-Found")));
            return 204;
        }
        if ("/watch/settings".equals(path)) return 200;
        if ("/watch/pair".equals(path)) return 204;
        boolean command = "/watch/command".equals(path);
        boolean page = "/watch/page".equals(path);
        if (!command && !page && !"/watch".equals(path)) return 404;
        byte[] body = request.getRequestBody().readNBytes(4097);
        if (body.length > 4096) return 413;

        try {
            if (!(mapper.readTree(body) instanceof tools.jackson.databind.node.ObjectNode json)) return 400;
            var key = json.remove("id");
            String id = key == null ? "legacy" : key.asString("");
            if (!id.matches("[a-zA-Z0-9_-]{1,64}")) return 400;
            if (page) {
                var p = mapper.treeToValue(json, PageTask.class);
                if (store.get().allow("web-"+id,p.name())) {
                    links.remember(client,"web-"+id);
                    pages.accept("web-" + id,p);
                }
                return 204;
            }
            if (command) {
                if (!json.path("seconds").isIntegralNumber() || !json.path("phase").isString()
                        || !json.path("name").isString()
                        || (json.hasNonNull("code") && !json.path("code").isIntegralNumber())) return 400;
                if (store.get().commands()) commands.accept("cmd-" + id, mapper.treeToValue(json, CommandTask.class));
                return 204;
            }
            if (!json.path("received").isIntegralNumber() || !json.path("total").isIntegralNumber()
                    || !json.path("name").isString()) return 400;
            if (store.get().downloads()) {
                var download = mapper.treeToValue(json, Download.class);
                if (download.state() == Download.State.COMPLETE) links.remember(client,"dl-"+id);
                sink.accept("dl-" + id,download);
            }
        } catch (tools.jackson.core.JacksonException | IllegalArgumentException ex) {
            return 400;
        }

        return 204;
    }
}
