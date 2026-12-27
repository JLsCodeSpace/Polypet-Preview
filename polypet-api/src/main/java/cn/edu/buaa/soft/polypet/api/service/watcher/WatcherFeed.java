package cn.edu.buaa.soft.polypet.api.service.watcher;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import java.util.List;
import java.util.function.Consumer;

/** 监看展示入口。所有方法在 JavaFX 线程使用，业务条目独占接收端和任务。 */
public interface WatcherFeed {
    /** 展示条目只读快照并发出本地操作请求。 */
    ServiceKey<WatcherFeed> KEY = ServiceKey.of("watcher-feed", WatcherFeed.class);

    /** 单行显示数据。操作仅携带本地定义的文字，不含来源地址或配对密钥。 */
    record Task(String id, String name, String detail, double progress, String state, long seen,
                List<Double> curve, boolean pinned, String action) {
        /** 隔离业务采样序列。 */
        public Task { curve = List.copyOf(curve); }
    }

    /** 进行中和历史共用同一版本的偏好。 */
    record Snapshot(List<Task> running, List<Task> history, boolean follow, boolean fold,
                    boolean hide, int delay, boolean panel, boolean bubble, boolean requested) {
        /** 固定列表，防止后续采样修改当前帧。 */
        public Snapshot { running=List.copyOf(running); history=List.copyOf(history); }
    }

    /** 普通刷新、一次性提醒、手动打开、设置修改和来源定位反馈。 */
    enum Kind { UPDATE, ANNOUNCE, OPEN, SETTINGS, MESSAGE }
    /** 恢复时只读快照，不重播旧通知。 */
    record Change(Kind kind, Task task, String message) {}

    /** 读取当前任务及偏好。 */
    Snapshot snapshot();
    /** 订阅后续变化。撤销只移除订阅。 */
    Disposable subscribe(Consumer<Change> listener);
    /** 切换指定任务置顶。 */
    void pin(String id);
    /** 按任务身份复核来源能力再执行。 */
    void act(String id);
    /** 清除内存中的已完成记录。 */
    void clearHistory();
    /** 主动打开新建任务窗口。 */
    void create();
    /** 主动打开设置。 */
    void settings();
    /** 用户点击复制时在业务条目内部操作剪贴板。 */
    boolean copyKey();
    /** 记住面板打开意图，使服务重建后能恢复。 */
    void requested(boolean show);
}
