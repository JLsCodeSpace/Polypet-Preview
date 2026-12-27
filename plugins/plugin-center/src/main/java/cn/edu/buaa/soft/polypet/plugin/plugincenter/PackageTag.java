package cn.edu.buaa.soft.polypet.plugin.plugincenter;

/** 插件包卡片标题旁的小标签：文字和配色样式类一起定义，新增一种标签不用改界面代码。 */
enum PackageTag {
    /** 含必需条目，开关不可用。 */
    ESSENTIAL("必需", "tag-neutral"),
    /** 有条目故障。 */
    FAILED("异常", "tag-danger"),
    /** 有条目在等待依赖的服务。 */
    WAITING("等待依赖", "tag-warn"),
    /** 已安装，但配置里没有用到它的条目。 */
    UNCONFIGURED("未配置", "tag-neutral"),
    /** 配置引用的插件找不到所在的包。 */
    UNAVAILABLE("包不可用", "tag-danger");

    private final String label;
    private final String styleClass;

    PackageTag(String label, String styleClass) {
        this.label = label;
        this.styleClass = styleClass;
    }

    String label() {
        return label;
    }

    String styleClass() {
        return styleClass;
    }
}
