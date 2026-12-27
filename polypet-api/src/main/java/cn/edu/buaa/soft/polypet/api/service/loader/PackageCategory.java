package cn.edu.buaa.soft.polypet.api.service.loader;

/**
 * 插件包的归属，决定它在控制中心的哪一页出现。由插件包在 {@code plugin.json} 的 {@code category} 中自己声明。
 */
public enum PackageCategory {
    /** 给用户玩的功能，如角色包、表情、计数；显示在「插件」页。清单不写 {@code category} 时取这个值。 */
    FEATURE,
    /** 让程序跑起来的基础部件，如桌宠窗口、托盘、输入监听；显示在「设置」页。 */
    SYSTEM
}
