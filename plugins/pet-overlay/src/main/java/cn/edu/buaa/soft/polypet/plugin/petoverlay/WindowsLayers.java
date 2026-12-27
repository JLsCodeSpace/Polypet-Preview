package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import com.sun.jna.Function;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.*;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.ByteByReference;
import com.sun.jna.ptr.IntByReference;

import java.util.*;

/** 后台读取顶层窗口的前后顺序与边界。不读取其他应用的标题、进程路径或画面。 */
final class WindowsLayers {
    private final User32 user = User32.INSTANCE;
    private final Function attribute = Function.getFunction("dwmapi", "DwmGetWindowAttribute", Function.ALT_CONVENTION);
    private final Function top = Function.getFunction("user32", "GetTopWindow", Function.ALT_CONVENTION);
    private static final int CLOAKED = 14, FRAME_BOUNDS = 9;
    private static final DWORD NEXT = new DWORD(2);
    private final int self = (int) ProcessHandle.current().pid();

    List<Occlusion.Layer> snapshot() {
        var result = new ArrayList<Occlusion.Layer>();
        var seen = new HashSet<HWND>();
        Pointer first = top.invokePointer(new Object[]{null});
        if (first == null) return List.of();
        // 句柄随时可能失效或换序，限制遍历并防环。不把插件回调交给共享的 JNA。
        for (HWND h = new HWND(first); h != null && seen.size() < 4096 && seen.add(h);
             h = user.GetWindow(h, NEXT)) {
            if (Thread.currentThread().isInterrupted()) return List.of();
            if (!user.IsWindowVisible(h)
                    || (user.GetWindowLong(h, WinUser.GWL_STYLE) & WinUser.WS_MINIMIZE) != 0) continue;
            var pid = new IntByReference();
            if (user.GetWindowThreadProcessId(h, pid) == 0) continue;
            boolean local = pid.getValue() == self;
            if (!local && !opaque(h)) continue;
            RECT r = new RECT();
            if (!user.GetWindowRect(h, r)) continue;
            if (!local) {
                // 去掉普通窗口的透明缩放边框。JavaFX 自身使用完整窗口边界做匹配。
                var frame = new RECT();
                if (attribute.invokeInt(new Object[]{h, FRAME_BOUNDS, frame.getPointer(), frame.size()}) == 0) {
                    frame.read();
                    r = frame;
                }
            }
            if (r.right > r.left && r.bottom > r.top)
                result.add(new Occlusion.Layer(new Rect(r.left, r.top, r.right-r.left, r.bottom-r.top), local));
        }
        return List.copyOf(result);
    }

    private boolean opaque(HWND h) {
        int style = user.GetWindowLong(h, WinUser.GWL_EXSTYLE);
        if ((style & WinUser.WS_EX_TRANSPARENT) != 0) return false;
        if ((style & WinUser.WS_EX_LAYERED) != 0) {
            var alpha = new ByteByReference();
            var flags = new IntByReference();
            if (!user.GetLayeredWindowAttributes(h, new IntByReference(), alpha, flags)
                    || flags.getValue() != 2 || Byte.toUnsignedInt(alpha.getValue()) != 255) return false;
        }
        var cloaked = new IntByReference();
        return attribute.invokeInt(new Object[]{h, CLOAKED, cloaked.getPointer(), 4}) == 0 && cloaked.getValue() == 0;
    }
}
