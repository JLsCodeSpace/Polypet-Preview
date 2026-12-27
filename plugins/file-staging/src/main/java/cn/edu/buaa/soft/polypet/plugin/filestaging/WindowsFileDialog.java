package cn.edu.buaa.soft.polypet.plugin.filestaging;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.BaseTSD.LONG_PTR;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.Win32Exception;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.LRESULT;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.win32.StdCallLibrary;

import java.io.File;
import java.lang.ref.Reference;
import java.util.function.Supplier;

/** 跟踪一次 JavaFX 原生选框的 Windows 句柄，在同一界面线程请求取消。 */
final class WindowsFileDialog {
    private static final int WH_CBT = 5;
    private static final int HCBT_DESTROYWND = 4;
    private static final int HCBT_ACTIVATE = 5;
    private static final int IDCANCEL = 2;

    private final String ownerTitle;
    private final String title;
    private HWND window;
    private boolean closing;

    WindowsFileDialog(String ownerTitle, String title) {
        this.ownerTitle = ownerTitle;
        this.title = title;
    }

    File show(Supplier<File> open) {
        if (!Platform.isWindows()) {
            return open.get();
        }
        User32 windows = User32.INSTANCE;
        CbtCallback callback = this::windowEvent;
        var hook = windows.SetWindowsHookEx(WH_CBT, callback, null, Kernel32.INSTANCE.GetCurrentThreadId());
        if (hook == null) {
            throw new Win32Exception(Kernel32.INSTANCE.GetLastError());
        }
        try {
            return open.get();
        } finally {
            boolean removed = windows.UnhookWindowsHookEx(hook);
            Reference.reachabilityFence(callback);
            if (!removed) {
                throw new Win32Exception(Kernel32.INSTANCE.GetLastError());
            }
        }
    }

    void close() {
        if (closing) {
            return;
        }
        closing = true;
        if (window != null) {
            requestClose(window);
        }
    }

    private LRESULT windowEvent(int code, WPARAM word, LPARAM data) {
        User32 windows = User32.INSTANCE;
        if (code == HCBT_ACTIVATE && window == null) {
            var candidate = new HWND(Pointer.createConstant(word.longValue()));
            HWND owner = windows.GetWindow(candidate, new DWORD(WinUser.GW_OWNER));
            if (isDialog(candidate) && hasTitle(candidate, title) && hasTitle(owner, ownerTitle)) {
                window = candidate;
                if (closing) {
                    requestClose(window);
                }
            }
        } else if (code == HCBT_DESTROYWND && window != null
                && Pointer.nativeValue(window.getPointer()) == word.longValue()) {
            window = null;
        }
        return windows.CallNextHookEx(null, code, word, data);
    }

    private static boolean isDialog(HWND window) {
        char[] windowClass = new char[8];
        User32.INSTANCE.GetClassName(window, windowClass, windowClass.length);
        return "#32770".equals(Native.toString(windowClass));
    }

    private static boolean hasTitle(HWND window, String title) {
        if (window == null) {
            return false;
        }
        char[] text = new char[title.length() + 2];
        User32.INSTANCE.GetWindowText(window, text, text.length);
        return title.equals(Native.toString(text));
    }

    private static void requestClose(HWND window) {
        User32 windows = User32.INSTANCE;
        HWND popup = windows.GetWindow(window, new DWORD(WinUser.GW_ENABLEDPOPUP));
        if (popup != null && !window.equals(popup)
                && windows.GetWindowThreadProcessId(popup, null) == Kernel32.INSTANCE.GetCurrentThreadId()) {
            // 覆盖确认只有「是」和「否」时会忽略 WM_CLOSE。以取消结果结束这个模态子窗口。
            boolean cancelled = !windows.IsWindowEnabled(window) && isDialog(popup)
                    && Native.load("user32", DialogControl.class).EndDialog(popup, new LONG_PTR(IDCANCEL));
            if (!cancelled) {
                postClose(popup);
            }
        }
        postClose(window);
    }

    private static void postClose(HWND window) {
        User32.INSTANCE.PostMessage(window, WinUser.WM_CLOSE, new WPARAM(0), new LPARAM(0));
    }

    private interface DialogControl extends StdCallLibrary {
        boolean EndDialog(HWND window, LONG_PTR result);
    }

    private interface CbtCallback extends WinUser.HOOKPROC {
        LRESULT callback(int code, WPARAM word, LPARAM data);
    }
}
