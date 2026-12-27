package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 一张插件包卡片背后的数据：包信息加上配置里用到它的条目。
 *
 * <p>只做判断，不碰界面，所以能脱离 JavaFX 单独测试。找不到包的条目合成一个「包不可用」的摘要，放在「设置」页。
 */
final class PackageSummary {

    private final String id;
    private final String name;
    private final String version;
    private final PackageCategory category;
    private final String packageDescription;
    private final boolean available;
    private final List<EntryInfo> entries;
    private final Prerequisites prerequisites;

    private PackageSummary(String id, String name, String version, PackageCategory category, String packageDescription,
                           boolean available, List<EntryInfo> entries, Prerequisites prerequisites) {
        this.id = id;
        this.name = name;
        this.version = version;
        this.category = category;
        this.packageDescription = packageDescription;
        this.available = available;
        this.entries = List.copyOf(entries);
        this.prerequisites = Objects.requireNonNull(prerequisites, "前提判断");
    }

    /** 已安装的包，{@code entries} 可以为空（装了但没配置）。 */
    static PackageSummary of(PackageInfo info, List<EntryInfo> entries, Prerequisites prerequisites) {
        Objects.requireNonNull(info, "包信息");
        return new PackageSummary(info.id(), info.name(), info.version(), info.category(), info.description(), true,
                entries, prerequisites);
    }

    /** 配置引用了、却找不到所在包的条目。 */
    static PackageSummary missing(List<EntryInfo> entries, Prerequisites prerequisites) {
        return new PackageSummary("", "找不到的插件", "", PackageCategory.SYSTEM, "", false, entries, prerequisites);
    }

    String id() {
        return id;
    }

    String name() {
        return name;
    }

    /** 版本号；找不到包时为空串。 */
    String version() {
        return version;
    }

    PackageCategory category() {
        return category;
    }

    List<EntryInfo> entries() {
        return entries;
    }

    /** 一行说明：优先用整个包的说明，其次取第一个有说明的条目；都没有时说明为什么。 */
    String description() {
        if (!available) {
            return "配置里用到的插件不在任何已安装的插件包中";
        }
        if (!packageDescription.isBlank()) {
            return packageDescription;
        }
        return entries.stream().map(EntryInfo::description).filter(text -> !text.isBlank()).findFirst()
                .orElse(entries.isEmpty() ? "已安装，配置里还没有使用它" : "");
    }

    /** 卡片上的标签，顺序固定。 */
    List<PackageTag> tags() {
        List<PackageTag> tags = new ArrayList<>();
        if (!available) {
            tags.add(PackageTag.UNAVAILABLE);
        }
        if (entries.isEmpty()) {
            tags.add(PackageTag.UNCONFIGURED);
        }
        if (hasEssential()) {
            tags.add(PackageTag.ESSENTIAL);
        }
        if (count(EntryStatus.FAILED) > 0 && available) {
            tags.add(PackageTag.FAILED);
        }
        if (count(EntryStatus.PENDING) > 0) {
            tags.add(PackageTag.WAITING);
        }
        return tags;
    }

    /** 卡片开关能否操作：要有条目，且没有必需条目。必需包里的非必需条目到详情页逐个启停。 */
    boolean switchable() {
        return !entries.isEmpty() && !hasEssential();
    }

    /** 条目的开关显示为开：没有停用，不管是运行、等待还是故障。 */
    static boolean isOn(EntryInfo entry) {
        return entry.status() != EntryStatus.DISABLED;
    }

    /** 卡片开关显示为开：至少有一个条目没停用。 */
    boolean switchedOn() {
        return entries.stream().anyMatch(PackageSummary::isOn);
    }

    /** 整体开启还缺什么；不缺，或已经有条目开着时为空。 */
    Optional<String> unmet() {
        return prerequisites.unmet(entries);
    }

    /** 单独开启某个条目还缺什么；不缺，或它已经开着时为空。 */
    Optional<String> unmet(EntryInfo entry) {
        return prerequisites.unmet(entry);
    }

    /** 开着的条目 id，关闭前记下来供以后恢复。故障的排在后面，与别的条目冲突时让正常的优先。 */
    List<String> switchedOnIds() {
        return entries.stream().filter(PackageSummary::isOn)
                .sorted(Comparator.comparing(entry -> entry.status() == EntryStatus.FAILED))
                .map(EntryInfo::id).toList();
    }

    /**
     * 整体开启时要启用的条目。有记录时只恢复记录中仍然存在的，否则用全部条目。
     * 提供同一服务的条目不能同时启用，例如两个角色，只取排在最前的一个。
     */
    List<EntryInfo> toResume(List<String> remembered) {
        List<EntryInfo> known = remembered.stream()
                .flatMap(id -> entries.stream().filter(entry -> entry.id().equals(id))).toList();
        List<EntryInfo> chosen = new ArrayList<>();
        Set<String> provided = new HashSet<>();
        for (EntryInfo entry : known.isEmpty() ? entries : known) {
            if (Collections.disjoint(provided, entry.provides())) {
                provided.addAll(entry.provides());
                chosen.add(entry);
            }
        }
        return List.copyOf(chosen);
    }

    /** 详情页「包含的组件」后的计数，如「共 2 个 · 1 运行中 · 1 已停用」；为 0 的状态不写。 */
    String componentCounts() {
        StringBuilder text = new StringBuilder("共 ").append(entries.size()).append(" 个");
        appendCount(text, EntryStatus.ACTIVE, "运行中");
        appendCount(text, EntryStatus.PENDING, "等待");
        appendCount(text, EntryStatus.DISABLED, "已停用");
        appendCount(text, EntryStatus.FAILED, "异常");
        return text.toString();
    }

    /** 故障条目的「条目 id：原因」，供卡片下方的红字。 */
    List<String> failures() {
        return entries.stream().filter(entry -> entry.status() == EntryStatus.FAILED)
                .map(entry -> entry.id() + "：" + entry.failureReason()).toList();
    }

    private boolean hasEssential() {
        return entries.stream().anyMatch(EntryInfo::essential);
    }

    private long count(EntryStatus status) {
        return entries.stream().filter(entry -> entry.status() == status).count();
    }

    private void appendCount(StringBuilder text, EntryStatus status, String label) {
        long count = count(status);
        if (count > 0) {
            text.append(" · ").append(count).append(' ').append(label);
        }
    }
}
