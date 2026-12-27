package cn.edu.buaa.soft.polypet.kernel.startup;

import cn.edu.buaa.soft.polypet.api.Logger;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/**
 * 应用内共用的错误日志。按调用来源创建 Logger，并将错误集中写入 error.log。
 *
 * <p>依赖倒转与多态：插件只接触 API 的 Logger 接口，文件策略留在内核。
 */
public final class KernelLog {

    private static final long ROTATION_BYTES = 1024 * 1024;

    private final Path file;

    /** 为指定数据目录创建日志对象，首次写错误时创建日志目录。 */
    public KernelLog(AppPaths paths) {
        file = paths.errorLog();
    }

    /** 工厂方法返回标记为内核的 Logger，用于记录启动和配置错误。 */
    public Logger forKernel() {
        return new ScopedLogger(this, "内核");
    }

    /** 工厂方法返回带来源的 Logger；各条目共用同一个负责落盘的 KernelLog。 */
    public Logger forPlugin(String entryId, String version) {
        return new ScopedLogger(this, "条目 " + entryId + "，版本 " + version);
    }

    private synchronized void appendError(String text) {
        try {
            Files.createDirectories(file.getParent());
            byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
            // 多个条目共享此对象，轮换与追加在同一把锁内完成。
            if (Files.exists(file) && Files.size(file) + encoded.length > ROTATION_BYTES) {
                Files.move(file, file.resolveSibling("error.log.1"), StandardCopyOption.REPLACE_EXISTING);
            }
            Files.write(file, encoded, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException failure) {
            System.err.println("无法写入错误日志 " + file + "：" + failure.getMessage());
            System.err.print(text);
        }
    }

    private record ScopedLogger(KernelLog owner, String source) implements Logger {

        @Override
        public void info(String message) {
            System.out.print(format("INFO", message, null));
        }

        @Override
        public void warn(String message) {
            warn(message, null);
        }

        @Override
        public void warn(String message, Throwable error) {
            System.err.print(format("WARN", message, error));
        }

        @Override
        public void error(String message, Throwable error) {
            owner.appendError(format("ERROR", message, error));
        }

        private String format(String level, String message, Throwable error) {
            StringWriter result = new StringWriter();
            PrintWriter writer = new PrintWriter(result);
            writer.printf("%s [%s] [%s] %s%n", Instant.now(), level, source, message);
            if (error != null) {
                error.printStackTrace(writer);
            }
            return result.toString();
        }
    }
}
