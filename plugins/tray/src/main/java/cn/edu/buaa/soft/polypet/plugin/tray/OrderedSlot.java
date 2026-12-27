package cn.edu.buaa.soft.polypet.plugin.tray;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.Slot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.ToIntFunction;

/**
 * 插槽的通用实现：按排序值排列内容（相同时按添加先后），内容变化时在 JavaFX 线程上通知拥有者刷新界面。
 *
 * <p>{@link #add} 返回的句柄由拥有者的 {@code ctx.effect} 管理（{@code Disposable} 文档建议的做法）：
 * 贡献者无论手动移除还是卸载时移除，刷新界面都算清理任务，一定执行；拥有者卸载时，全部内容随之撤销。
 * 任何线程都可以添加和移除。与 {@code pet-window} 中的同名类相同：插件之间不能有编译期依赖，所以各自保留一份。
 *
 * @param <T> 插槽接受的内容类型
 */
final class OrderedSlot<T> implements Slot<T> {

    private final Context owner;
    private final ToIntFunction<T> order;
    private final Runnable changed;
    private final List<Entry<T>> entries = new ArrayList<>();
    private long added;

    /**
     * @param owner   插槽拥有者的上下文
     * @param order   取内容的排序值，越小越靠前
     * @param changed 内容变化后要在 JavaFX 线程上执行的刷新
     */
    OrderedSlot(Context owner, ToIntFunction<T> order, Runnable changed) {
        this.owner = Objects.requireNonNull(owner, "拥有者");
        this.order = Objects.requireNonNull(order, "排序值");
        this.changed = Objects.requireNonNull(changed, "刷新");
    }

    @Override
    public Disposable add(T item) {
        Objects.requireNonNull(item, "插槽内容不能为 null");
        return owner.effect(() -> {
            Entry<T> entry = insert(item);
            owner.ui(changed);
            return () -> {
                remove(entry);
                owner.ui(changed);
            };
        });
    }

    /** 当前内容的快照，已按排序值排好。 */
    synchronized List<T> items() {
        return entries.stream()
                .sorted(Comparator.comparingInt((Entry<T> entry) -> entry.order).thenComparingLong(entry -> entry.sequence))
                .map(entry -> entry.item)
                .toList();
    }

    private synchronized Entry<T> insert(T item) {
        Entry<T> entry = new Entry<>(item, order.applyAsInt(item), added++);
        entries.add(entry);
        return entry;
    }

    private synchronized void remove(Entry<T> entry) {
        entries.remove(entry);
    }

    /** 一项内容。按身份比较，同一个对象添加两次也是两项。 */
    private static final class Entry<T> {
        private final T item;
        private final int order;
        private final long sequence;

        private Entry(T item, int order, long sequence) {
            this.item = item;
            this.order = order;
            this.sequence = sequence;
        }
    }
}
