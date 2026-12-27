package cn.edu.buaa.soft.polypet.plugin.watcher;

/** 命令对象只由本机界面构造，外部上报的数据不能指定可执行内容。 */
record TaskAction(String label, Runnable run) {}
