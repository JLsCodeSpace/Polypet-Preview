package cn.edu.buaa.soft.polypet.api;

import java.util.Objects;

/**
 * 一个菜单项：文字加点击回调。用于桌宠右键菜单（{@code pet.menu()}）和托盘菜单（{@code tray.menu()}）。
 *
 * <p><b>排序：</b>{@code order} 小的排在前面，相同时按添加顺序。各插件启动顺序不固定，
 * 所以需要固定位置的项要写明 {@code order}；约定"退出"用 {@link #ORDER_LAST}。
 *
 * <p><b>贡献者：</b>回调用自己的 ctx 包一层，出错时记到自己名下；它属于 {@link Context#ui} 所说的普通任务，
 * 自己停用后，已排队还没执行的点击会被丢弃：
 * {@code new MenuItem("插件中心", () -> ctx.ui(this::open))}。
 *
 * <p><b>拥有者：</b>在 JavaFX 线程上调用 {@code action}，并捕获它抛出的异常、写入日志，
 * 不把它算作自己的故障。
 *
 * @param label  显示的文字，不能为空白
 * @param order  排序值，越小越靠前
 * @param action 点击时执行；不要阻塞，耗时工作转到后台
 */
public record MenuItem(String label, int order, Runnable action) {

    /** 默认排序值。 */
    public static final int ORDER_DEFAULT = 0;

    /** 留给"退出"等必须排在最后的项。 */
    public static final int ORDER_LAST = 1000;

    /**
     * 校验参数。
     *
     * @throws NullPointerException     {@code label} 或 {@code action} 为 {@code null}
     * @throws IllegalArgumentException {@code label} 为空白
     */
    public MenuItem {
        Objects.requireNonNull(label, "菜单文字不能为 null");
        Objects.requireNonNull(action, "菜单回调不能为 null");
        if (label.isBlank()) {
            throw new IllegalArgumentException("菜单文字不能为空白");
        }
    }

    /**
     * 创建一个使用默认排序值的菜单项。
     *
     * @throws NullPointerException     {@code label} 或 {@code action} 为 {@code null}
     * @throws IllegalArgumentException {@code label} 为空白
     */
    public MenuItem(String label, Runnable action) {
        this(label, ORDER_DEFAULT, action);
    }
}
