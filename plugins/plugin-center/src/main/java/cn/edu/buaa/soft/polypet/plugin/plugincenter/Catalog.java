package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 某一时刻的插件包目录：把内核给的包列表和条目快照按包归组。
 *
 * <p>每次刷新界面都重新组装一份，不缓存状态，所以不会和内核不同步。
 */
final class Catalog {

    private final List<PackageSummary> summaries;

    /**
     * @param packages 已安装的包，按显示顺序
     * @param entries  配置里的条目，按配置顺序
     */
    Catalog(List<PackageInfo> packages, List<EntryInfo> entries) {
        Map<String, List<EntryInfo>> byPackage = new LinkedHashMap<>();
        for (PackageInfo info : packages) {
            byPackage.put(info.id(), new ArrayList<>());
        }
        List<EntryInfo> orphans = new ArrayList<>();
        for (EntryInfo entry : entries) {
            List<EntryInfo> group = byPackage.get(entry.packageId());
            if (group == null) {
                orphans.add(entry);
            } else {
                group.add(entry);
            }
        }
        Prerequisites prerequisites = new Prerequisites(packages, entries);
        List<PackageSummary> list = new ArrayList<>();
        for (PackageInfo info : packages) {
            list.add(PackageSummary.of(info, byPackage.get(info.id()), prerequisites));
        }
        if (!orphans.isEmpty()) {
            list.add(PackageSummary.missing(orphans, prerequisites));
        }
        summaries = List.copyOf(list);
    }

    /** 属于某一页的包，顺序与构造时一致。 */
    List<PackageSummary> in(PackageCategory category) {
        return summaries.stream().filter(summary -> summary.category() == category).toList();
    }

    /** 按包 id 查找；找不到包的条目合成的摘要 id 为空串。 */
    Optional<PackageSummary> find(String packageId) {
        return summaries.stream().filter(summary -> summary.id().equals(packageId)).findFirst();
    }
}
