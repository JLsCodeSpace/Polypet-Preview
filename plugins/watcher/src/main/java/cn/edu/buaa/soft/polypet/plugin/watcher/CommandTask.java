package cn.edu.buaa.soft.polypet.plugin.watcher;

/** 状态快照只接受预定义阶段和简短包名，不接受可执行的命令或终端原文。 */
record CommandTask(String name, Phase phase, long seconds, Integer code, String metric) {
    enum Phase {
        RUNNING("执行中"), COLLECTING("解析依赖"), DOWNLOADING("下载中"), CACHED("使用缓存"),
        BUILDING("构建中"), INSTALLING("安装中"), SATISFIED("检查已安装依赖"),
        ENCODING("转码中 · 秒"), RECEIVING("接收对象"), RESOLVING("解析增量"),
        SUCCESS("执行成功"), FAILED("执行失败"), CANCELLED("已取消");

        final String label;
        Phase(String label) { this.label = label; }
    }

    double progress() {
        if (metric == null) return -1;
        String[] parts = metric.split(" ")[0].split("/");
        return Math.min(1, Double.parseDouble(parts[0]) / Double.parseDouble(parts[1]));
    }

    CommandTask {
        if (metric != null && !metric.matches("[0-9]{1,8}/[1-9][0-9]{0,7}( loss [0-9]{1,16}([.][0-9]{1,16})?)?"))
            throw new IllegalArgumentException("进度无效");
        if (name == null || !name.matches("[A-Za-z0-9_.+ -]{1,80}") || phase == null || seconds < 0
                || (code != null) != (phase == Phase.SUCCESS || phase == Phase.FAILED || phase == Phase.CANCELLED)
                || code != null && (code == 0) != (phase == Phase.SUCCESS)) {
            throw new IllegalArgumentException("命令状态无效");
        }
    }

    String summary() {
        return phase.label + (metric == null ? "" : "  " + metric) + "   ·   " + seconds + " 秒" + (code == null ? "" : "   ·   退出码 " + code);
    }
}
