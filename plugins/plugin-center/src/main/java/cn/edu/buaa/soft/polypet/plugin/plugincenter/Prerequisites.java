package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 判断停用的条目现在能不能开启：它缺少的每项必需服务都要有开着的条目来提供，否则开启后只会一直等待。
 *
 * <p>只看清单声明的服务名，不认识任何具体插件，所以新增插件不用改这里。提供方开着但还没就绪时不阻止，
 * 开启后显示等待，就绪后自动运行。
 */
final class Prerequisites {

    private final Map<String, String> packageNames;
    private final List<EntryInfo> entries;

    /**
     * @param packages 已安装的包，用于在提示里写出包名
     * @param entries  配置里的全部条目
     */
    Prerequisites(List<PackageInfo> packages, List<EntryInfo> entries) {
        this.packageNames = packages.stream().collect(Collectors.toMap(PackageInfo::id, PackageInfo::name));
        this.entries = List.copyOf(entries);
    }

    /** 单独开启一个条目还缺什么，写成给用户看的一句话。不缺，或条目本来就开着时为空。 */
    Optional<String> unmet(EntryInfo entry) {
        return unmet(entry, List.of());
    }

    /** 把几个条目一起开启还缺什么：它们互相提供的服务不算缺，只要有一个能用就不阻止。 */
    Optional<String> unmet(List<EntryInfo> together) {
        List<Optional<String>> reasons = together.stream().map(entry -> unmet(entry, together)).toList();
        return reasons.stream().allMatch(Optional::isPresent)
                ? reasons.stream().flatMap(Optional::stream).findFirst() : Optional.empty();
    }

    private Optional<String> unmet(EntryInfo entry, List<EntryInfo> together) {
        if (PackageSummary.isOn(entry)) {
            return Optional.empty();
        }
        for (String service : entry.missingServices()) {
            List<EntryInfo> providers = entries.stream().filter(other -> other.provides().contains(service)).toList();
            if (providers.stream().noneMatch(other -> PackageSummary.isOn(other) || together.contains(other))) {
                return Optional.of(providers.isEmpty() ? "没有可用的插件提供 " + service
                        : "需要先开启" + providers.stream().map(this::locate).collect(Collectors.joining(" 或")));
            }
        }
        return Optional.empty();
    }

    /** 用户能照着找到的说法：在哪个包的详情里，是哪一行，以及说明的第一句。 */
    private String locate(EntryInfo provider) {
        String place = "「" + packageNames.getOrDefault(provider.packageId(), provider.packageId()) + "」里的 " + provider.id();
        String summary = provider.description().split("。", 2)[0];
        return summary.isBlank() ? place : place + "（" + summary + "）";
    }
}
