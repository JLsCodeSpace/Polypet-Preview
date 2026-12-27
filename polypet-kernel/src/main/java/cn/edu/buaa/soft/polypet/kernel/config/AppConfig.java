package cn.edu.buaa.soft.polypet.kernel.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 应用组合，按配置顺序保存扁平的插件条目。
 *
 * <p>封装与信息专家：组合自己保证条目 ID 唯一，并负责按 ID 生成启停后的新快照。
 */
public record AppConfig(int version, List<Entry> entries) {

    /** 当前支持的应用配置版本。 */
    public static final int VERSION = 1;

    /** 校验版本和条目身份，并复制列表以保护配置快照。 */
    public AppConfig {
        if (version != VERSION) {
            throw new IllegalArgumentException("不支持的 polypet.json 版本：" + version);
        }
        if (entries == null) {
            throw new IllegalArgumentException("polypet.json 必须提供 entries 列表");
        }
        entries = List.copyOf(entries);
        Set<String> seenIds = new HashSet<>();
        for (Entry entry : entries) {
            if (!seenIds.add(entry.id())) {
                throw new IllegalArgumentException("重复的条目 ID：" + entry.id());
            }
        }
    }

    /**
     * 返回按指定状态更新后的快照，保留条目位置及其插件配置。
     *
     * @throws IllegalArgumentException 条目不存在
     */
    public AppConfig withDisabled(String entryId, boolean disabled) {
        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            if (entry.id().equals(entryId)) {
                if (entry.disabled() == disabled) {
                    return this;
                }
                List<Entry> updated = new ArrayList<>(entries);
                updated.set(index, new Entry(entry.id(), entry.plugin(), disabled, entry.config));
                return new AppConfig(version, updated);
            }
        }
        throw new IllegalArgumentException("没有这个条目：" + entryId);
    }

    /** 配置中的单个插件实例。config 的具体类型由该插件定义。 */
    public record Entry(String id, String plugin, boolean disabled,
                        @JsonInclude(JsonInclude.Include.NON_NULL) JsonNode config) {

        /** 校验必填标识并复制 JSON 节点，使调用方无法修改快照内部的数据。 */
        public Entry {
            if (id == null || id.isBlank() || plugin == null || plugin.isBlank()) {
                throw new IllegalArgumentException("条目必须填写 id 和 plugin");
            }
            config = config == null ? null : config.deepCopy();
        }

        /** 返回插件配置的副本，省略配置时返回 null。 */
        @Override
        public JsonNode config() {
            // 封装：Jackson 的对象树可变，读写两端都不能共享内部节点。
            return config == null ? null : config.deepCopy();
        }
    }
}
