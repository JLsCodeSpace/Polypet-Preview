package cn.edu.buaa.soft.polypet.plugin.watcher;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

import static cn.edu.buaa.soft.polypet.plugin.watcher.TaskManager.State;

/** 文件采样策略。只读元数据，记录首轮基线，每项只提醒一次。 */
final class FileWatch implements LocalWatch {
    enum Rule {
        APPEAR("文件出现"), CHANGE("文件修改"), DELETE("文件删除"), SIZE("达到指定大小"),
        STABLE("文件停止写入"), EXTENSION("目录新增指定后缀的文件");

        private final String label;
        Rule(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private final Path path;
    private final Rule rule;
    private final long limit;
    private final String extension;
    private Signature last;
    private long changed;
    private Set<Path> previous;
    private record Signature(long bytes, java.nio.file.attribute.FileTime modified, Object key) {}

    FileWatch(Path target, Rule rule, long value, String suffix) {
        path=target.normalize();
        this.rule=rule;
        if (!path.isAbsolute() || path.getFileName()==null || path.toString().startsWith("\\\\"))
            throw new IllegalArgumentException("请填写本机文件或目录的完整路径");
        if (rule==Rule.SIZE && (value<1 || value>1_000_000_000))
            throw new IllegalArgumentException("请填写 1 至 10 亿之间的整数 KiB");
        if (rule==Rule.STABLE && (value<2 || value>86400))
            throw new IllegalArgumentException("请填写 2 至 86400 秒之间的整数");
        limit=value;
        extension=suffix.strip().toLowerCase(Locale.ROOT).replaceFirst("^[.]","");
        if (rule==Rule.EXTENSION && !extension.matches("[a-z0-9_-]+([.][a-z0-9_-]+)*"))
            throw new IllegalArgumentException("请填写一个文件后缀，例如 zip");
    }

    @Override public String key() {
        return path+"|"+rule+"|"+limit+"|"+extension;
    }
    @Override public String name() { return path.getFileName().toString(); }
    @Override public String newId() { return "file-"+UUID.randomUUID(); }
    @Override public Path folder() { return rule==Rule.EXTENSION ? path : path.getParent(); }

    @Override public TaskManager.Row sample(String id, long now) throws IOException {
        if (rule==Rule.EXTENSION) return scan(id,now);
        BasicFileAttributes a;
        try { a = attributes(path); }
        catch (NoSuchFileException missing) {
            if (!attributes(folder()).isDirectory()) throw missing;
            if (rule==Rule.DELETE && last!=null) return done(id,"文件已删除",now);
            if (rule==Rule.DELETE || rule==Rule.CHANGE)
                return failure(id,"目标文件不存在，无法比较",now);
            last=null;
            return waiting(id,"等待文件出现  ·  "+rule,-1,now);
        }
        if (!a.isRegularFile()) return failure(id,"请选择普通文件",now);
        var current = new Signature(a.size(),a.lastModifiedTime(),a.fileKey());
        boolean different=!current.equals(last);
        boolean first=last==null;
        last=current;
        if (different) changed=now;
        long seconds=Math.max(0,now-changed)/1000;
        long bytes=limit*1024;
        return switch (rule) {
            case APPEAR -> done(id,"文件已出现",now);
            case DELETE -> waiting(id,"等待文件删除",-1,now);
            case CHANGE -> different && !first ? done(id,"文件已修改",now) : waiting(id,"等待文件修改",-1,now);
            case SIZE -> a.size()>=bytes ? done(id,"文件已达到 "+limit+" KiB",now)
                    : waiting(id,a.size()/1024+" / "+limit+" KiB",a.size()/(double)bytes,now);
            case STABLE -> seconds>=limit ? done(id,"大小和修改时间已稳定 "+limit+" 秒",now)
                    : waiting(id,"连续未变化  "+seconds+" / "+limit+" 秒",seconds/(double)limit,now);
            case EXTENSION -> throw new IllegalStateException();
        };
    }

    private static BasicFileAttributes attributes(Path file) throws IOException {
        return Files.readAttributes(file,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
    }

    private TaskManager.Row scan(String id,long now) throws IOException {
        if (!attributes(path).isDirectory()) return failure(id,"目标目录不可用",now);
        Set<Path> found=new HashSet<>();
        int count=0;
        try (var stream=Files.newDirectoryStream(path)) {
            for (var file:stream) {
                if (++count>4096) return failure(id,"目录超过 4096 项，请选择更小的目录",now);
                var child=file.getFileName();
                if (!child.toString().toLowerCase(Locale.ROOT).endsWith("."+extension)) continue;
                try { if (!attributes(file).isRegularFile()) continue; }
                catch (NoSuchFileException removed) { continue; }
                if (previous!=null && !previous.contains(child))
                    return new TaskManager.Row(id,child.toString(),"新增文件  ·  "+name(),1,State.SUCCESS,now);
                found.add(child);
            }
        }
        previous=found;
        return waiting(id,"等待新增 ."+extension+" 文件",-1,now);
    }

    private TaskManager.Row waiting(String id,String detail,double progress,long now) {
        return new TaskManager.Row(id,name(),detail,progress,State.LIVE,now);
    }
    private TaskManager.Row done(String id,String detail,long now) {
        return new TaskManager.Row(id,name(),detail,1,State.SUCCESS,now);
    }
    private TaskManager.Row failure(String id,String detail,long now) {
        return new TaskManager.Row(id,name(),detail,-1,State.LOST,now);
    }
}
