package cn.edu.buaa.soft.polypet.plugin.plugincenter;

import cn.edu.buaa.soft.polypet.api.service.loader.PackageCategory;

/**
 * 控制中心侧栏的一页。两页的布局完全相同，只是标题和显示哪一类包不同，所以用数据区分，不写两套页面类。
 */
enum Section {
    PLUGINS("插件", "启用或停用给桌宠添加能力的插件", PackageCategory.FEATURE, "nav-plugins.svgpath", 1.5),
    SETTINGS("设置", "桌宠窗口、托盘、输入监听等基础部件的状态与开关", PackageCategory.SYSTEM, "nav-settings.svgpath", 2);

    private final String title;
    private final String subtitle;
    private final PackageCategory category;
    private final String icon;
    private final double iconStroke;

    Section(String title, String subtitle, PackageCategory category, String icon, double iconStroke) {
        this.title = title;
        this.subtitle = subtitle;
        this.category = category;
        this.icon = icon;
        this.iconStroke = iconStroke;
    }

    String title() {
        return title;
    }

    String subtitle() {
        return subtitle;
    }

    PackageCategory category() {
        return category;
    }

    /** 侧栏图标：存放 SVG 路径数据的资源名。 */
    String icon() {
        return icon;
    }

    /** 侧栏图标的描边宽度。 */
    double iconStroke() {
        return iconStroke;
    }
}
