package cn.edu.buaa.soft.polypet.plugin.watcher;


/** 每次保存生成一个不可变快照，浏览器接收端和 FX 线程无需共享可变控件。 */
record WatcherSettings(boolean downloads, boolean commands, boolean judge, boolean accoding,
                       boolean luogu, boolean xiji, boolean follow, boolean fold, boolean hide,
                       boolean success, boolean failure, boolean sound, int delay, boolean reactions,
                       Mode mode, int stallSeconds) {
    enum Mode {
        PANEL("完整面板"), BUBBLE("轻量气泡"), ACTION("纯动作");
        private final String label;
        Mode(String label) { this.label = label; }
        String label() { return label; }
    }

    WatcherSettings(boolean downloads, boolean commands, boolean judge, boolean accoding,
                    boolean luogu, boolean xiji, boolean follow, boolean fold, boolean hide,
                    boolean success, boolean failure, boolean sound, int delay, boolean reactions) {
        this(downloads,commands,judge,accoding,luogu,xiji,follow,fold,hide,success,failure,sound,
                delay,reactions,Mode.PANEL,0);
    }
    static WatcherSettings defaults() {
        return new WatcherSettings(true,true,true,true,true,true,true,true,true,true,true,false,6,true);
    }

    WatcherSettings {
        if (mode == null) mode = Mode.PANEL;
        if (stallSeconds != 0 && (stallSeconds < 10 || stallSeconds > 3600))
            throw new IllegalArgumentException("停滞提醒须为 10 至 3600 秒");
        if (delay < 2 || delay > 60) throw new IllegalArgumentException("延时须为 2 至 60 秒");
    }

    boolean allow(String id, String name) {
        if (id.startsWith("cmd-")) return commands;
        if (id.startsWith("dl-")) return downloads;
        if (!id.startsWith("web-")) return true;
        if (name.startsWith("Accoding ·")) return judge && accoding;
        if (name.startsWith("洛谷 ·")) return judge && luogu;
        if (name.startsWith("希冀 ·")) return judge && xiji;
        return true;
    }

    boolean notifyFor(TaskManager.State state) {
        return switch (state) {
            case SUCCESS, ENDED -> success;
            case ERROR, PARTIAL, LOST -> failure;
            case STALLED -> stallSeconds>0;
            default -> true;
        };
    }
}
