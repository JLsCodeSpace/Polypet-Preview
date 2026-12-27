package cn.edu.buaa.soft.polypet.plugin.watcher;

import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.function.Consumer;

/** 本机与扩展间的单用途信箱。仅允许用户点击后返回本次浏览器会话已经上报的任务。 */
final class BrowserLinks {
    private record Pending(String client, String task, long until, Consumer<String> reply) {}
    private final LinkedHashMap<String, String> owners = new LinkedHashMap<>();
    private final LinkedHashMap<String, Pending> waiting = new LinkedHashMap<>();
    private final LinkedHashMap<String, Pending> sent = new LinkedHashMap<>();
    private boolean closed;

    synchronized void remember(String client, String id) {
        if (client == null || !client.matches("[a-f0-9]{32}")) return;
        owners.putLast(id, client);
        if (owners.size() > 128) owners.pollFirstEntry();
    }

    synchronized boolean known(String id) { return owners.containsKey(id); }

    synchronized void open(String id, Consumer<String> reply) {
        var client = owners.get(id);
        if (closed || client == null || sent.size()+waiting.size() >= 12) {
            reply.accept("来源不可用，请检查扩展");
            return;
        }
        waiting.put(UUID.randomUUID().toString(), new Pending(client,id,System.nanoTime()+6_000_000_000L,reply));
        notifyAll();
    }

    // HTTP 虚拟线程等待，FX 线程只负责入队。每次点击只会交付给原会话一次。
    synchronized String poll(String client, long millis) throws InterruptedException {
        long end = System.nanoTime()+millis*1_000_000L;
        while (!closed) {
            long now = System.nanoTime();
            var it = waiting.entrySet().iterator();
            while (it.hasNext()) {
                var item = it.next();
                var p = item.getValue();
                if (p.client.equals(client) && now-p.until < 0) {
                    sent.put(item.getKey(),p);
                    String result = item.getKey()+" "+p.task;
                    it.remove();
                    return result;
                }
            }
            long left = end-now;
            if (left <= 0) break;
            wait(Math.max(1,left/1_000_000L));
        }
        return "";
    }

    synchronized void acknowledge(String client, String ticket, boolean ok) {
        var p = sent.get(ticket);
        if (p == null || !p.client.equals(client)) return;
        sent.remove(ticket);
        p.reply.accept(ok ? "已定位来源" : "来源已关闭或不可用");
    }

    synchronized void expire(long now) {
        for (var pending : java.util.List.of(waiting,sent)) {
            pending.values().removeIf(p -> {
                if (now-p.until < 0) return false;
                p.reply.accept("扩展未响应，请检查连接");
                return true;
            });
        }
    }

    synchronized void close() {
        closed = true;
        waiting.clear();
        sent.clear();
        owners.clear();
        notifyAll();
    }
}
