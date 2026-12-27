package cn.edu.buaa.soft.polypet.api;

/**
 * 一次可撤销的注册：调用 {@link #dispose()} 就把当初注册的东西撤掉。
 *
 * <p>Polypet 里所有"注册"类操作（提供服务、监听事件、往插槽里加内容、定时器……）都返回它。
 * 插件卸载时，内核按注册的逆序调用本插件名下的全部 {@code Disposable}，这是运行时停用、
 * 热重载和插件类加载器能被回收的前提。
 *
 * <p><b>谁负责调用：</b>由 {@link Context} 方法返回的，内核会在卸载时自动调用，插件也可以提前手动调用；
 * 从服务（如 {@link Slot#add}）得到的，必须交给 {@link Context#track} 挂到本插件，否则卸载时不会被撤销。
 *
 * <p><b>实现要求：</b>必须幂等（第二次及以后的调用什么也不做），并且不抛异常；
 * 可能在任何线程上被调用，需要碰界面时由实现方自行转到 JavaFX 线程，即调用 {@code ctx.ui(…)}。
 *
 * <p><b>界面清理的保证范围：</b>只有由 ctx 创建的撤销句柄（{@code provide}、{@code effect}、{@code on}、定时器、
 * {@code plugin} 的返回值）被调用时，内核才能把其中直接提交的 {@code ui} 任务认作清理任务，
 * 无论手动撤销还是卸载时撤销都保证执行（见 {@link Context#ui}）。服务自己创建的句柄（如 {@link Slot#add} 的返回值），
 * 只在卸载时经 {@link Context#track} 由内核调用才有这一保证；插件手动调用它时，内核看不到这次调用。
 * 服务若希望手动撤销时也有保证，可以让 {@code add} 返回由自己的 {@code ctx.effect} 管理的句柄。
 */
@FunctionalInterface
public interface Disposable {

    /**
     * 撤销这次注册。重复调用无副作用。
     */
    void dispose();
}
