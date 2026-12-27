package cn.edu.buaa.soft.polypet.plugin.windownotes;

import com.sun.jna.Function;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinBase.FILETIME;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 仅读取顶层窗口信息。每次重新查询标题，并在返回前复核前台句柄及进程。 */
final class WindowsForegroundSource implements ForegroundWindowSource {
    private static final int DWMWA_CLOAKED = 14;
    private static final Set<String> TRANSIENT_CLASSES = Set.of("Shell_TrayWnd", "Shell_SecondaryTrayWnd",
            "NotifyIconOverflowWindow", "XamlExplorerHostIslandWindow", "MultitaskingViewFrame",
            "TaskSwitcherWnd", "TaskSwitcherOverlayWnd", "#32768");
    private static final Set<String> SHELL_APPS = Set.of("shellexperiencehost.exe", "startmenuexperiencehost.exe",
            "searchhost.exe", "textinputhost.exe", "shellhost.exe");

    private final int self = (int) ProcessHandle.current().pid();
    private final User32 user = User32.INSTANCE;
    private final Kernel32 kernel = Kernel32.INSTANCE;
    private final Function attribute = Function.getFunction("dwmapi", "DwmGetWindowAttribute", Function.ALT_CONVENTION);

    @Override
    public Sample foreground() {
        HWND handle = user.GetForegroundWindow();
        if (handle == null) {
            return Sample.of(Kind.UNKNOWN);
        }
        Sample sample = inspect(handle);
        return handle.equals(user.GetForegroundWindow()) ? sample : Sample.of(Kind.UNKNOWN);
    }

    @Override
    public List<WindowSnapshot> windows() {
        // EnumWindows 的插件回调类会被共享 JNA 的选项缓存保留。只传句柄，避免跨加载器注册回调。
        // 先按 Z 序抓取句柄，再读标题。枚举中途窗口被关闭或重排时，不重复访问已有句柄。
        Set<HWND> handles = new LinkedHashSet<>();
        HWND current = null;
        while (handles.size() < 16_384 && !Thread.currentThread().isInterrupted()) {
            current = user.FindWindowEx(null, current, null, null);
            if (current == null || !handles.add(current)) {
                break;
            }
        }
        List<WindowSnapshot> result = new ArrayList<>();
        for (HWND handle : handles) {
            if (Thread.currentThread().isInterrupted()) {
                break;
            }
            if (user.IsWindowVisible(handle) && pid(handle) != self && user.GetWindowTextLength(handle) > 0) {
                Sample sample = inspect(handle);
                if (sample.kind() == Kind.EXTERNAL) {
                    result.add(sample.window());
                }
            }
        }
        return List.copyOf(result);
    }

    @Override
    public boolean alive(WindowSnapshot.Identity identity) {
        HWND handle = new HWND(Pointer.createConstant(identity.handle()));
        return pid(handle) == identity.pid() && identity.equals(process(handle, identity.pid(), null));
    }

    private Sample inspect(HWND handle) {
        int pid = pid(handle);
        if (pid == self) {
            return Sample.of(Kind.IGNORED);
        }
        if (pid == 0 || !user.IsWindowVisible(handle)) {
            return Sample.of(Kind.UNKNOWN);
        }
        char[] name = new char[256];
        int count = user.GetClassName(handle, name, name.length);
        String type = new String(name, 0, count);
        if (TRANSIENT_CLASSES.contains(type)) {
            return Sample.of(Kind.IGNORED);
        }
        if (type.equals("Progman") || type.equals("WorkerW")) {
            return Sample.of(Kind.DESKTOP);
        }
        if (count == 0 || (user.GetWindowLong(handle, WinUser.GWL_STYLE) & WinUser.WS_MINIMIZE) != 0
                || cloaked(handle)) {
            return Sample.of(Kind.UNKNOWN);
        }
        char[] path = new char[32768];
        WindowSnapshot.Identity identity = process(handle, pid, path);
        if (identity == null) {
            return Sample.of(Kind.UNKNOWN);
        }
        String exe = com.sun.jna.Native.toString(path);
        String app = WindowSnapshot.appName(exe).toLowerCase(Locale.ROOT);
        if (SHELL_APPS.contains(app)) {
            return Sample.of(Kind.IGNORED);
        }
        if (app.equals("applicationframehost.exe")) {
            // 不把多个使用系统宿主的应用当作同一个可执行文件。
            return Sample.of(Kind.UNKNOWN);
        }
        char[] title = new char[8193];
        int length = user.GetWindowText(handle, title, title.length);
        String caption = new String(title, 0, length).strip();
        if (exe.isBlank() || caption.isBlank() || length == title.length - 1 || pid(handle) != pid) {
            return Sample.of(Kind.UNKNOWN);
        }
        return Sample.external(new WindowSnapshot(identity, exe, caption));
    }

    private boolean cloaked(HWND handle) {
        IntByReference hidden = new IntByReference();
        return attribute.invokeInt(new Object[]{handle, DWMWA_CLOAKED, hidden, Integer.BYTES}) != 0
                || hidden.getValue() != 0;
    }

    private int pid(HWND handle) {
        IntByReference pid = new IntByReference();
        return user.GetWindowThreadProcessId(handle, pid) == 0 ? 0 : pid.getValue();
    }

    private WindowSnapshot.Identity process(HWND hwnd, int pid, char[] path) {
        var process = kernel.OpenProcess(WinNT.PROCESS_QUERY_LIMITED_INFORMATION, false, pid);
        if (process == null) {
            return null;
        }
        try {
            FILETIME start = new FILETIME();
            if (!kernel.GetProcessTimes(process, start, new FILETIME(), new FILETIME(), new FILETIME())) {
                return null;
            }
            if (path != null && !kernel.QueryFullProcessImageName(process, 0, path, new IntByReference(path.length))) {
                return null;
            }
            long ticks = ((long) start.dwHighDateTime << 32) | Integer.toUnsignedLong(start.dwLowDateTime);
            return ticks > 0 ? new WindowSnapshot.Identity(Pointer.nativeValue(hwnd.getPointer()), pid, ticks) : null;
        } finally {
            kernel.CloseHandle(process);
        }
    }
}
