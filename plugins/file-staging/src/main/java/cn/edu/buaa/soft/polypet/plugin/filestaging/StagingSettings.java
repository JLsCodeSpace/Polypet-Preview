package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;

import java.io.IOException;
import java.util.function.Consumer;

/** 读取和保存设置期间，界面暂停使用依赖设置的入口。 */
final class StagingSettings {
    private final Context ctx;
    private final StagingStore store;
    private final StagingWork work;
    private final Consumer<String> changed;
    private StagingPreferences current = StagingPreferences.DEFAULT;
    private boolean pending = true;

    StagingSettings(Context ctx, StagingStore store, StagingWork work, Consumer<String> changed) {
        this.ctx = ctx;
        this.store = store;
        this.work = work;
        this.changed = changed;
    }

    void load() {
        work.edit(() -> {
            try {
                complete(store.loadPreferences(), "");
            } catch (IOException | RuntimeException failure) {
                ctx.logger().error("读取暂存设置失败", failure);
                complete(StagingPreferences.DEFAULT, "无法读取暂存设置，已使用默认方式");
            }
        });
    }

    void save(StagingPreferences updated) {
        if (pending || !work.active()) {
            return;
        }
        pending = true;
        ctx.ui(() -> changed.accept("正在保存暂存设置…"));
        work.edit(() -> {
            try {
                store.savePreferences(updated);
                complete(updated, "暂存设置已保存");
            } catch (IOException | RuntimeException failure) {
                ctx.logger().error("保存暂存设置失败", failure);
                complete(updated, "未能写入暂存设置，新设置仅在本次运行有效");
            }
        });
    }

    private void complete(StagingPreferences applied, String message) {
        ctx.ui(() -> {
            current = applied;
            pending = false;
            changed.accept(message);
        });
    }

    boolean pending() {
        return pending;
    }

    StagingPreferences current() {
        return current;
    }
}
