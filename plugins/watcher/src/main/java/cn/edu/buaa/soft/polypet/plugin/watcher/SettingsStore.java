package cn.edu.buaa.soft.polypet.plugin.watcher;

import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.file.*;
import java.util.Map;

/** 封装配置文件及浏览器心跳。只把浏览器需要的开关发回扩展。 */
final class SettingsStore {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private volatile WatcherSettings value = WatcherSettings.defaults();
    private volatile long seen;
    private volatile String client = "";
    private Path file;
    private volatile String warning = "";

    void load(Path dir) throws IOException {
        Files.createDirectories(dir);
        value = WatcherSettings.defaults();
        warning = "";
        file = dir.resolve("watcher.json");
        if (!Files.exists(file)) return;
        try {
            if (!(mapper.readTree(Files.readAllBytes(file)) instanceof tools.jackson.databind.node.ObjectNode json))
                throw new IllegalArgumentException();
            // 0.6 配置没有动作开关，只补新增字段，保留用户原有的提醒偏好。
            if (!json.has("reactions")) json.put("reactions", WatcherSettings.defaults().reactions());
            if (!json.has("mode")) json.put("mode", WatcherSettings.Mode.PANEL.name());
            if (!json.has("stallSeconds")) json.put("stallSeconds", 0);
            value = mapper.treeToValue(json, WatcherSettings.class);
        } catch (RuntimeException | IOException e) {
            warning = "设置读取失败，暂用默认值";
        }
    }

    WatcherSettings get() { return value; }
    String warning() { return warning; }

    void save(WatcherSettings next) throws IOException {
        Path tmp = Files.createTempFile(file.getParent(),"settings-", ".tmp");
        try {
            Files.write(tmp,mapper.writeValueAsBytes(next));
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            value = next;
            warning = "";
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    byte[] sync(String browser, String permissions) {
        if ("offline".equals(browser)) seen = 0;
        else {
            String label = "Edge".equals(browser) ? "Edge" : "Chromium";
            client = label + " 已连接   ·   " + switch (permissions == null ? "" : permissions) {
                case "11" -> "两站已授权";
                case "10" -> "仅 Accoding 已授权";
                case "01" -> "仅洛谷已授权";
                default -> "OJ 未授权";
            };
            seen = System.nanoTime();
        }
        var s = value;
        return mapper.writeValueAsBytes(Map.of("downloads",s.downloads(),"judge",s.judge(),
                "accoding",s.judge() && s.accoding(),"luogu",s.judge() && s.luogu(),"xiji",s.judge() && s.xiji()));
    }

    String connection() {
        return seen != 0 && System.nanoTime()-seen < 90_000_000_000L ? client : "等待浏览器连接";
    }
}
