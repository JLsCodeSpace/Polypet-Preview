package cn.edu.buaa.soft.polypet.plugin.watcher;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.MenuItem;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.watcher.WatcherFeed;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.UUID;

/** 桌宠任务监看入口。配对密钥仅保存在插件自己的数据目录。 */
public final class WatcherPlugin implements Plugin<Void> {
    /** 管理接收端、监看会话和菜单的生命周期，端口占用时由内核报告启动失败。 */
    @Override
    public void apply(Context ctx, Void config) {
        Pet pet = ctx.get(Pet.KEY);
        WatchSession session = new WatchSession();
        ctx.effect(() -> {
            String key = loadKey(ctx.dataDir());
            var bridge = new DownloadBridge(key,
                    (id,d) -> ctx.ui(() -> session.download(id,d)),
                    (id,c) -> ctx.ui(() -> session.command(id,c)),
                    (id,p) -> ctx.ui(() -> session.update(TaskFeed.page(id,p,session.now()))));
            bridge.settings().load(ctx.dataDir());
            var server = bridge.start(47831);
            var writer = java.util.concurrent.Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
            var local = new LocalMonitor(session::update,ctx::ui,ctx.logger()::warn);
            ctx.ui(() -> session.configure(bridge.settings(), next -> writer.execute(() -> {
                try {
                    bridge.settings().save(next);
                    ctx.ui(() -> session.saved(true));
                } catch (IOException | RuntimeException e) {
                    ctx.ui(() -> session.saved(false));
                }
            })));
            session.attach(key, pet, ctx, bridge.links(), local);
            return () -> {
                local.close();
                bridge.links().close();
                server.stop(0);
                writer.close();
                session.stop();
                ctx.ui(session::close);
            };
        });
        ctx.provide(WatcherFeed.KEY, session);
        ctx.setInterval(Duration.ofSeconds(2), () -> ctx.ui(session::checkTimeout));
        ctx.track(pet.menu().add(new MenuItem("监看设置", 46, () -> ctx.ui(session::settings))));
        ctx.track(pet.menu().add(new MenuItem("新建监看", 47, () -> ctx.ui(session::create))));
        ctx.track(pet.menu().add(new MenuItem("帮我盯一下", 45, () -> ctx.ui(session::show))));
    }

    private String loadKey(Path dir) throws IOException {
        Files.createDirectories(dir);
        Path key = dir.resolve("pair.key");
        if (Files.exists(key)) return UUID.fromString(Files.readString(key).trim()).toString();
        String value = UUID.randomUUID().toString();
        Path tmp = Files.createTempFile(dir, "pair-", ".tmp");
        try {
            Files.writeString(tmp, value);
            Files.move(tmp, key, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
        return value;
    }
}
