package cn.edu.buaa.soft.polypet.plugin.watcher;

import java.util.UUID;

/** 本机采样策略。只有用户选定的资源进入后台轮询。 */
interface LocalWatch {
    String key();
    String name();
    TaskManager.Row sample(String id, long now) throws java.io.IOException;
    default java.nio.file.Path folder() { return null; }
    default String newId() { return "proc-"+UUID.randomUUID(); }
}
