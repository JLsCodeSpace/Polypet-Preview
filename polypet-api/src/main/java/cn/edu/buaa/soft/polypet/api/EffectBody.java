package cn.edu.buaa.soft.polypet.api;

/**
 * effect 的主体：获取一项资源，并返回释放它的撤销函数。
 *
 * <p>交给 {@link Context#effect(EffectBody)} 执行。适合包装窗口、线程、文件句柄、系统钩子等
 * "打开后必须关闭"的资源，例如后台线程：
 *
 * <pre>{@code
 * ctx.effect(() -> {
 *     Thread worker = Thread.ofPlatform().start(this::loop);
 *     return worker::interrupt;
 * });
 * }</pre>
 *
 * <p>窗口只能在 JavaFX 线程上创建和关闭，而获取和撤销资源时都不能假定当前是 JavaFX 线程，所以两头都经过
 * {@link Context#ui}。撤销函数里直接提交的 {@code ui} 任务属于清理任务，无论提前手动撤销还是卸载时撤销都保证执行，
 * 窗口一定会关掉；
 * 但创建窗口的任务若在执行前条目就已停止，会被丢弃，所以关闭前要判空：
 *
 * <pre>{@code
 * private Stage stage;   // 插件的实例字段，只在 JavaFX 线程上读写
 *
 * ctx.effect(() -> {
 *     ctx.ui(() -> {
 *         stage = new Stage();
 *         stage.show();
 *     });
 *     return () -> ctx.ui(() -> {
 *         if (stage != null) {
 *             stage.close();
 *         }
 *     });
 * });
 * }</pre>
 */
@FunctionalInterface
public interface EffectBody {

    /**
     * 获取资源。在调用 {@link Context#effect} 的线程上同步执行。
     *
     * @return 释放该资源的撤销函数，不得为 {@code null}；它会在插件卸载时被调用一次
     * @throws Exception 获取资源失败；此时视为什么都没有注册，资源应由本方法自行清理
     */
    Disposable run() throws Exception;
}
