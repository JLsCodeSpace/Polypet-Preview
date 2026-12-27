package cn.edu.buaa.soft.polypet.plugin.watcher;

/** 不可变值对象。未知总大小时保留不确定进度，完成以浏览器事件为准。 */
record Download(String name, long received, long total, State state) {
    enum State { ACTIVE, PAUSED, COMPLETE, INTERRUPTED, CANCELLED }

    Download {
        if (name == null || name.isBlank() || name.length() > 255 || name.matches("(?s).*[\\\\/\\p{Cntrl}].*")
                || received < 0 || total < -1 || state == null) {
            throw new IllegalArgumentException("下载数据无效");
        }
    }

    // Chromium 保存网页时，received 和 total 可能是资源个数。仅凭文件名无法区分普通 HTML 下载。
    boolean hasByteCounts() {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return !lower.endsWith(".html") && !lower.endsWith(".htm") && !lower.endsWith(".xhtml");
    }

    double progress() {
        if (state == State.COMPLETE) return 1;
        return total > 0 ? Math.min(1, (double) received / total) : -1;
    }
}
