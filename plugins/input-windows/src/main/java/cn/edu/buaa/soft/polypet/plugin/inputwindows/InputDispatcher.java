package cn.edu.buaa.soft.polypet.plugin.inputwindows;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.service.input.Device;
import cn.edu.buaa.soft.polypet.api.service.input.InputSignal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.function.BooleanSupplier;

import static cn.edu.buaa.soft.polypet.api.service.input.InputSource.*;

/** 一次启用独占的输入队列；按键状态仅由分发线程访问。 */
final class InputDispatcher {
    private final Context ctx;
    private final ArrayDeque<Edge> queue = new ArrayDeque<>();
    private final PressState state = new PressState();
    private boolean closed;

    InputDispatcher(Context ctx) {
        this.ctx = ctx;
    }

    Disposable start() {
        Thread.ofPlatform().daemon().name("polypet-input").start(this::dispatch);
        return this::close;
    }

    synchronized void offer(Edge edge) {
        if (!closed) {
            queue.addLast(edge);
            notifyAll();
        }
    }

    synchronized void close() {
        closed = true;
        queue.clear();
        notifyAll();
    }

    // EventBus 已取得监听器快照，返回 true 即开始向该快照发布。与 close 由同一把锁排序。
    private synchronized boolean isOpen() {
        return !closed;
    }

    private synchronized Edge take() throws InterruptedException {
        while (queue.isEmpty() && !closed) {
            wait();
        }
        return queue.pollFirst();
    }

    private void dispatch() {
        try {
            Edge edge;
            while ((edge = take()) != null) {
                state.deliver(ctx, edge, this::isOpen);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            close();
        }
    }

    record Edge(int slot, Device device, boolean down, Instant time) {}

    static final class PressState {
        private final BitSet physical = new BitSet();
        private final BitSet accepted = new BitSet();

        void deliver(Context ctx, Edge edge, BooleanSupplier open) {
            if (physical.get(edge.slot()) == edge.down()) return;
            physical.set(edge.slot(), edge.down());
            if (edge.down()) {
                var signal = new InputSignal(edge.device(), edge.time(), accepted.cardinality() + 1);
                if (Boolean.TRUE.equals(ctx.waterfall(FILTER, signal, () -> true))
                        && ctx.emitIf(TAP, signal, open)) {
                    accepted.set(edge.slot());
                }
            } else if (accepted.get(edge.slot())) {
                accepted.clear(edge.slot());
                ctx.emitIf(RELEASE, new InputSignal(edge.device(), edge.time(), accepted.cardinality()), open);
            }
        }
    }
}
