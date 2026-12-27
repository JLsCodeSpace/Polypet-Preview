package cn.edu.buaa.soft.polypet.kernel.startup;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;

/**
 * 单个数据目录的运行锁。持有对象期间，操作系统阻止其他实例获得同一把锁。
 *
 * <p>封装资源所有权：外部只持有 AutoCloseable 句柄，文件通道和锁由该对象管理。
 */
public final class SingleInstance implements AutoCloseable {

    private final FileChannel channel;

    private SingleInstance(FileChannel channel) {
        this.channel = channel;
    }

    /**
     * 尝试获得运行锁。当前已有实例持锁时返回空，调用方可提示用户。
     *
     * <p>静态工厂方法只在拿到锁后创建有效句柄，并在失败时关闭临时通道。
     *
     * @throws IOException 无法创建目录、打开锁文件或获取锁
     */
    public static Optional<SingleInstance> tryAcquire(AppPaths paths) throws IOException {
        Path lockFile = paths.lockFile();
        Files.createDirectories(lockFile.getParent());
        FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (channel.tryLock() != null) {
                return Optional.of(new SingleInstance(channel));
            }
        } catch (OverlappingFileLockException alreadyHeld) {
            // 同一个 JVM 的另一条通道持锁时，Java 用异常表示锁冲突。
        } catch (IOException | RuntimeException failure) {
            try {
                channel.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
        channel.close();
        return Optional.empty();
    }

    /** 关闭通道时释放锁。保留锁文件，确保后续进程始终锁住同一个文件。 */
    @Override
    public void close() throws IOException {
        channel.close();
    }
}
