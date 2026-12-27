package cn.edu.buaa.soft.polypet.plugin.watcher;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.win32.StdCallLibrary;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** 持有原始 ProcessHandle 与启动时间，防止 PID 复用时切换到另一个任务。 */
final class ProcessWatch implements LocalWatch {
    record Choice(ProcessHandle handle, Instant start, String name) {
        long pid() { return handle.pid(); }
        String age() {
            return elapsed(Duration.between(start,Instant.now()).toSeconds());
        }
        @Override public String toString() { return name + "   ·   PID " + pid(); }
    }

    private final Choice choice;
    private long lastCpu = -1;
    private long lastTime;
    private long quietSince;
    private long lastDuration;

    ProcessWatch(Choice choice) { this.choice = choice; }

    static Optional<Choice> inspect(ProcessHandle handle) {
        try {
            var info = handle.info();
            if (info.startInstant().isEmpty() || info.command().isEmpty()) return Optional.empty();
            var name = Path.of(info.command().get()).getFileName();
            if (name == null) return Optional.empty();
            return Optional.of(new Choice(handle,info.startInstant().get(),name.toString()));
        } catch (SecurityException | IllegalArgumentException denied) { return Optional.empty(); }
    }

    static List<Choice> choices() {
        try (var all = ProcessHandle.allProcesses()) {
            return all.filter(p -> p.pid()!=ProcessHandle.current().pid())
                    .map(ProcessWatch::inspect).flatMap(Optional::stream)
                    .sorted(Comparator.comparing(Choice::start).reversed()).toList();
        }
    }

    static String elapsed(long seconds) {
        seconds = Math.max(0,seconds);
        return "%02d:%02d:%02d".formatted(seconds/3600,seconds/60%60,seconds%60);
    }

    @Override public String key() { return "proc-"+choice.pid()+"-"+choice.start; }
    @Override public String name() { return choice.toString(); }

    @Override public TaskManager.Row sample(String id, long now) {
        var info = choice.handle.info();
        if (!choice.handle.isAlive() || info.startInstant().filter(t -> !choice.start.equals(t)).isPresent()) {
            String duration = lastTime==0 && lastCpu<0 ? "" : "  ·  上次采样 " + elapsed(lastDuration);
            return new TaskManager.Row(id,name(),"进程已结束"+duration,-1,TaskManager.State.ENDED,now);
        }
        if (info.startInstant().isEmpty()) return new TaskManager.Row(id,name(),
                "无法核对启动时间，已停止监看",-1,TaskManager.State.LOST,now);
        lastDuration = Duration.between(choice.start,Instant.now()).toSeconds();
        long cpu = info.totalCpuDuration().map(Duration::toMillis).orElse(-1L);
        String load = "采样中";
        if (cpu < 0) load = "不可用";
        else if (lastCpu >= 0 && now > lastTime && cpu >= lastCpu) {
            double usage = 100.0*(cpu-lastCpu)/(now-lastTime)/Runtime.getRuntime().availableProcessors();
            load = "%.1f%%".formatted(Math.min(100,usage));
        }
        if (cpu < 0 || lastCpu < 0 || cpu!=lastCpu) quietSince=now;
        lastCpu=cpu;
        lastTime=now;
        var detail = elapsed(lastDuration)+"   ·   CPU "+load+memory(choice.pid());
        if (now-quietSince>=60_000) detail+="   ·   低活动";
        return new TaskManager.Row(id,name(),detail,-1,TaskManager.State.LIVE,now);
    }

    // 只查询进程工作集大小，不读取进程内存内容。无权限时仍监看退出事件。
    private interface Counters extends StdCallLibrary {
        boolean GetProcessMemoryInfo(WinNT.HANDLE handle, com.sun.jna.Pointer counters, int size);
    }

    private Counters counters;
    private boolean unavailable;

    private String memory(long pid) {
        if (!Platform.isWindows() || unavailable) return "";
        try {
            if (counters == null) counters=Native.load("psapi",Counters.class);
            var kernel=Kernel32.INSTANCE;
            var handle=kernel.OpenProcess(WinNT.PROCESS_QUERY_LIMITED_INFORMATION,false,(int)pid);
            if (handle==null) return "";
            // PROCESS_MEMORY_COUNTERS 前两个字段是 DWORD，随后是峰值和当前工作集等八个 SIZE_T。
            int size=8+8*Native.SIZE_T_SIZE;
            try (var data=new Memory(size)) {
                data.setInt(0,size);
                if (!counters.GetProcessMemoryInfo(handle,data,size)) return "";
                long bytes=Native.SIZE_T_SIZE==8 ? data.getLong(16) : Integer.toUnsignedLong(data.getInt(12));
                return "   ·   %.1f MiB".formatted(bytes/1048576.0);
            } finally { kernel.CloseHandle(handle); }
        } catch (LinkageError | RuntimeException unsupported) {
            unavailable=true;
            return "";
        }
    }
}
