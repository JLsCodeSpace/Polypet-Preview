package cn.edu.buaa.soft.polypet.kernel.startup;

import java.nio.file.Path;
import java.util.Objects;

/**
 * 应用数据目录及其固定文件布局。
 *
 * <p>封装与单一职责：调用方提供数据根目录，子路径的命名由这里统一维护。
 */
public record AppPaths(Path homeDir) {

    /** 固定为规范化的绝对路径，避免调用方各自解释相对路径。 */
    public AppPaths {
        homeDir = Objects.requireNonNull(homeDir, "数据根目录不能为 null").toAbsolutePath().normalize();
    }

    /** 静态工厂方法按开发覆盖值、APPDATA、用户主目录的顺序选择根目录。 */
    public static AppPaths resolve() {
        return resolve(System.getProperty("polypet.home"), System.getenv("APPDATA"),
                Path.of(System.getProperty("user.home")));
    }

    static AppPaths resolve(String override, String appData, Path userHome) {
        if (override != null && !override.isBlank()) {
            return new AppPaths(Path.of(override));
        }
        if (appData != null && !appData.isBlank()) {
            return new AppPaths(Path.of(appData).resolve("Polypet"));
        }
        return new AppPaths(userHome.resolve(".polypet"));
    }

    /** 应用的插件组合配置。 */
    public Path configFile() {
        return homeDir.resolve("polypet.json");
    }

    /** 用户安装的插件 JAR 目录。 */
    public Path pluginsDir() {
        return homeDir.resolve("plugins");
    }

    /** 插件数据目录的父目录，各条目的子目录在实际使用时创建。 */
    public Path dataDir() {
        return homeDir.resolve("data");
    }

    /** 内核加载的 JAR 影子副本目录。 */
    public Path shadowDir() {
        return homeDir.resolve(".shadow");
    }

    /** 插件故障的详细日志文件。 */
    public Path errorLog() {
        return homeDir.resolve("logs").resolve("error.log");
    }

    /** 单实例锁文件，锁状态由操作系统维护。 */
    public Path lockFile() {
        return homeDir.resolve(".lock");
    }
}
