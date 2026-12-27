package cn.edu.buaa.soft.polypet.kernel.startup;

/** classpath 启动入口，负责显式转交给 JavaFX Application。 */
public final class PolypetMain {

    private PolypetMain() {
    }

    /** 将命令行参数交给 JavaFX 应用。 */
    public static void main(String[] args) {
        PolypetApplication.main(args);
    }
}
