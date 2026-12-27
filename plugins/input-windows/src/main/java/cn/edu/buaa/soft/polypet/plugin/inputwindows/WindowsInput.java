package cn.edu.buaa.soft.polypet.plugin.inputwindows;

import cn.edu.buaa.soft.polypet.api.*;
import cn.edu.buaa.soft.polypet.api.service.input.*;
import cn.edu.buaa.soft.polypet.plugin.inputwindows.InputDispatcher.Edge;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.*;
import com.sun.jna.platform.win32.WinDef.*;
import com.sun.jna.platform.win32.WinUser.*;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** 将全局输入转换为匿名桌宠事件。 */
public final class WindowsInput implements Plugin<Void>, InputSource {
    @Override
    public void apply(Context ctx, Void config) {
        start(ctx, input -> new Pump(ctx, input).start());
    }

    void start(Context ctx, Function<InputDispatcher, Disposable> installHooks) {
        var input = new InputDispatcher(ctx);
        ctx.effect(() -> installHooks.apply(input));
        ctx.effect(input::start);
        ctx.provide(KEY, this);
    }

    private static final class Pump {
        private final Context ctx;
        private final InputDispatcher input;
        private final CompletableFuture<Integer> ready = new CompletableFuture<>();
        private final LowLevelKeyboardProc keyboard = this::keyboard;
        private final LowLevelMouseProc mouse = this::mouse;

        Pump(Context ctx, InputDispatcher input) {
            this.ctx = ctx;
            this.input = input;
        }

        Disposable start() {
            Thread nativeThread = Thread.ofPlatform().daemon().name("polypet-hooks").start(this::loop);
            int id = ready.join();
            return () -> {
                if (!nativeThread.isAlive()) return;
                User32.INSTANCE.PostThreadMessage(id, WinUser.WM_QUIT, null, null);
                boolean interrupted = false;
                while (nativeThread.isAlive()) {
                    try {
                        nativeThread.join();
                    } catch (InterruptedException ignored) {
                        interrupted = true;
                    }
                }
                if (interrupted) Thread.currentThread().interrupt();
            };
        }

        private void loop() {
            HHOOK keys = null;
            HHOOK buttons = null;
            try {
                var user = User32.INSTANCE;
                var module = Kernel32.INSTANCE.GetModuleHandle(null);
                keys = user.SetWindowsHookEx(WinUser.WH_KEYBOARD_LL, keyboard, module, 0);
                if (keys == null) throw new Win32Exception(Kernel32.INSTANCE.GetLastError());
                buttons = user.SetWindowsHookEx(WinUser.WH_MOUSE_LL, mouse, module, 0);
                if (buttons == null) throw new Win32Exception(Kernel32.INSTANCE.GetLastError());
                MSG msg = new MSG();
                user.PeekMessage(msg, null, 0, 0, 0);
                ready.complete(Kernel32.INSTANCE.GetCurrentThreadId());
                int result;
                while ((result = user.GetMessage(msg, null, 0, 0)) > 0) {
                    user.TranslateMessage(msg);
                    user.DispatchMessage(msg);
                }
                if (result < 0) throw new Win32Exception(Kernel32.INSTANCE.GetLastError());
            } catch (Throwable error) {
                if (!ready.completeExceptionally(error)) ctx.logger().error("输入监听已停止", error);
            } finally {
                input.close();
                if (buttons != null) User32.INSTANCE.UnhookWindowsHookEx(buttons);
                if (keys != null) User32.INSTANCE.UnhookWindowsHookEx(keys);
            }
        }

        private LRESULT keyboard(int code, WPARAM msg, KBDLLHOOKSTRUCT key) {
            if (code >= 0) {
                boolean down = (key.flags & 0x80) == 0;
                input.offer(new Edge(key.vkCode, Device.KEYBOARD, down, Instant.now()));
            }
            return User32.INSTANCE.CallNextHookEx(null, code, msg, new LPARAM(Pointer.nativeValue(key.getPointer())));
        }

        private LRESULT mouse(int code, WPARAM msg, MSLLHOOKSTRUCT data) {
            if (code >= 0) {
                int message = msg.intValue();
                int slot = switch (message) {
                    case 0x201, 0x202 -> 256;
                    case 0x204, 0x205 -> 257;
                    case 0x207, 0x208 -> 258;
                    case 0x20b, 0x20c -> 258 + (data.mouseData >>> 16);
                    default -> -1;
                };
                if (slot >= 0) input.offer(new Edge(slot, Device.MOUSE,
                        message == 0x201 || message == 0x204 || message == 0x207 || message == 0x20b, Instant.now()));
            }
            return User32.INSTANCE.CallNextHookEx(null, code, msg, new LPARAM(Pointer.nativeValue(data.getPointer())));
        }
    }
}
