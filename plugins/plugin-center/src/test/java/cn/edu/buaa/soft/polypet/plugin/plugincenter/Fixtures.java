package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.service.loader.EntryInfo;
import cn.edu.buaa.soft.polypet.api.service.loader.EntryStatus;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;
import cn.edu.buaa.soft.polypet.api.service.loader.PackageInfo;

import java.util.List;

/** 测试用的包信息和条目快照。 */
final class Fixtures {

    private Fixtures() {
    }

    static PackageInfo pack(String id, PackageCategory category) {
        return new PackageInfo(id, id + "-名称", "0.1.0", category);
    }

    static EntryInfo entry(String id, String packageId, EntryStatus status) {
        return entry(id, packageId, status, false);
    }

    static EntryInfo entry(String id, String packageId, EntryStatus status, boolean essential) {
        List<String> missing = status == EntryStatus.PENDING ? List.of("input") : List.of();
        String reason = status == EntryStatus.FAILED ? "角色包文件损坏" : "";
        return new EntryInfo(id, id + "-plugin", packageId, "", essential, status, missing, reason);
    }

    /** 声明了提供 {@code provides} 的条目，运行中或已停用。 */
    static EntryInfo provider(String id, String packageId, EntryStatus status, String... provides) {
        return new EntryInfo(id, id + "-plugin", packageId, "", false, List.of(provides), status, List.of(), "");
    }

    /** 缺少 {@code missing} 的条目，已停用或等待中。 */
    static EntryInfo lacking(String id, String packageId, EntryStatus status, String... missing) {
        return new EntryInfo(id, id + "-plugin", packageId, "", false, status, List.of(missing), "");
    }

    /** 只由自己的条目组成的一个包。 */
    static PackageSummary summary(PackageInfo info, List<EntryInfo> entries) {
        return PackageSummary.of(info, entries, new Prerequisites(List.of(info), entries));
    }
}
