package cn.edu.buaa.soft.polypet.plugin.filestaging;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinError;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 锁定要移动的文件及已存在的数据流，核对后通过同一个句柄修改来源。 */
final class WindowsFileMove {
    private static final int FILE_RENAME_INFO_EX = 22;
    private static final int FILE_RENAME_FLAG_REPLACE_IF_EXISTS = 0x00000001;
    private static final int FILE_RENAME_FLAG_POSIX_SEMANTICS = 0x00000002;
    private static final int STREAM_NAME_OFFSET = 24;
    private static final int MAX_STREAM_INFO_BYTES = 16 * 1024 * 1024;

    private WindowsFileMove() {
    }

    static void finishCopy(StagingFiles.Original original, Path copy, StagingWork work,
                           StagingWork.FileCheck verifyOutput) throws IOException {
        if (Files.getFileStore(original.path()).equals(Files.getFileStore(copy))) {
            try {
                verifyAndCommit(original, copy, work, verifyOutput, true);
                return;
            } catch (AtomicMoveNotSupportedException unsupported) {
                // 重新打开副本并禁止替换，跨卷和不支持此重命名方式的文件系统共用该流程。
            }
        }
        removeAfterCopy(original, copy, work, verifyOutput);
    }

    static void removeAfterCopy(StagingFiles.Original original, Path copy, StagingWork work,
                                StagingWork.FileCheck verifyOutput) throws IOException {
        verifyAndCommit(original, copy, work, verifyOutput, false);
    }

    private static void verifyAndCommit(StagingFiles.Original original, Path copy, StagingWork work,
                                        StagingWork.FileCheck verifyOutput, boolean rename) throws IOException {
        Path source = original.path();
        boolean supportsStreams = StagingFiles.supportsStreams(source);
        int copyShare = rename ? WinNT.FILE_SHARE_READ | WinNT.FILE_SHARE_DELETE : WinNT.FILE_SHARE_READ;
        try (var input = open(source, nativeName(source), WinNT.GENERIC_READ | WinNT.DELETE, WinNT.FILE_SHARE_READ);
             var output = open(copy, nativeName(copy), WinNT.GENERIC_READ, copyShare);
             var streams = new StreamLocks()) {
            original.requireUnchanged();
            List<String> streamNames = StagingFiles.streams(source);
            verifyStreams(copy, streamNames);
            requireSameContents(input, output, work);
            for (String name : streamNames) {
                // 已打开的主数据流请求了删除权限，其他流打开时必须同意共享删除。
                var sourceStream = streams.open(source, name);
                var copyStream = streams.open(copy, name, copyShare);
                requireSameContents(sourceStream, copyStream, work);
            }
            verifyOutput.check();
            work.commit(() -> {
                original.requireUnchanged();
                verifyStreams(copy, streamNames);
                if (rename) {
                    verifyStreams(source, streamNames);
                    input.replaceCopy(copy);
                } else {
                    input.remove(supportsStreams, streamNames);
                }
            });
        }
    }

    private static void verifyStreams(Path path, List<String> expected) throws IOException {
        if (!StagingFiles.streams(path).equals(expected)) {
            throw new IOException("原文件或暂存副本的附加数据流发生变化");
        }
    }

    private static void requireSameContents(FileHandle source, FileHandle copy, StagingWork work) throws IOException {
        var left = new byte[64 * 1024];
        var right = new byte[left.length];
        var count = new IntByReference();
        while (true) {
            work.checkActive();
            int sourceLength = source.read(left, count);
            int copyLength = copy.read(right, count);
            if (sourceLength != copyLength || !Arrays.equals(left, 0, sourceLength, right, 0, copyLength)) {
                throw new IOException("原文件在复制期间发生变化");
            }
            if (sourceLength == 0) {
                return;
            }
        }
    }

    private static FileHandle open(Path path, String name, int access, int share) throws IOException {
        Kernel32 kernel = Kernel32.INSTANCE;
        WinNT.HANDLE handle = kernel.CreateFile(name, access, share, null, WinNT.OPEN_EXISTING,
                WinNT.FILE_FLAG_OPEN_REPARSE_POINT, null);
        if (WinBase.INVALID_HANDLE_VALUE.equals(handle)) {
            int code = kernel.GetLastError();
            if (code == WinError.ERROR_FILE_NOT_FOUND || code == WinError.ERROR_PATH_NOT_FOUND) {
                throw new NoSuchFileException(path.toString());
            }
            throw new IOException("无法保护「" + path.getFileName() + "」以核对移动（Windows 错误 " + code + "）");
        }
        return new FileHandle(path, handle);
    }

    private static String nativeName(Path path) {
        String name = path.toAbsolutePath().normalize().toString();
        return name.startsWith("\\\\") ? "\\\\?\\UNC\\" + name.substring(2) : "\\\\?\\" + name;
    }

    private record FileHandle(Path path, WinNT.HANDLE handle) implements AutoCloseable {
        int read(byte[] data, IntByReference count) throws IOException {
            Kernel32 kernel = Kernel32.INSTANCE;
            if (kernel.ReadFile(handle, data, data.length, count, null)) {
                return count.getValue();
            }
            int code = kernel.GetLastError();
            if (code == WinError.ERROR_HANDLE_EOF) {
                return 0;
            }
            throw new IOException("核对「" + path.getFileName() + "」时无法读取数据（Windows 错误 " + code + "）");
        }

        void replaceCopy(Path target) throws IOException {
            char[] name = nativeName(target).toCharArray();
            // FILE_RENAME_INFO 依次为替换标志、对齐的目录句柄、名称字节数和 UTF-16 名称。
            int lengthOffset = 2 * Native.POINTER_SIZE;
            int nameOffset = lengthOffset + Integer.BYTES;
            int nameBytes = name.length * Native.WCHAR_SIZE;
            try (var info = new Memory(nameOffset + nameBytes + Native.WCHAR_SIZE)) {
                info.clear();
                info.setInt(0, FILE_RENAME_FLAG_REPLACE_IF_EXISTS | FILE_RENAME_FLAG_POSIX_SEMANTICS);
                info.setInt(lengthOffset, nameBytes);
                info.write(nameOffset, name, 0, name.length);
                Kernel32 kernel = Kernel32.INSTANCE;
                if (kernel.SetFileInformationByHandle(handle, FILE_RENAME_INFO_EX, info, new DWORD(info.size()))) {
                    return;
                }
                int code = kernel.GetLastError();
                if (code == WinError.ERROR_NOT_SAME_DEVICE || code == WinError.ERROR_NOT_SUPPORTED
                        || code == WinError.ERROR_INVALID_FUNCTION || code == WinError.ERROR_INVALID_PARAMETER) {
                    throw new AtomicMoveNotSupportedException(path.toString(), target.toString(), "Windows 错误 " + code);
                }
                throw new IOException("无法将原件移动到暂存目录（Windows 错误 " + code + "）");
            }
        }

        void remove(boolean supportsStreams, List<String> verifiedStreams) throws IOException {
            setDeletePending(true);
            try {
                // 删除待定期间 Windows 禁止打开新的数据流。最后经同一句柄检查是否在核对中增加了数据流。
                if (supportsStreams && !streamNames().equals(verifiedStreams)) {
                    throw new IOException("原文件在核对期间增加或移除了附加数据流");
                }
            } catch (IOException | RuntimeException failure) {
                try {
                    setDeletePending(false);
                } catch (IOException rollback) {
                    failure.addSuppressed(rollback);
                }
                throw failure;
            }
        }

        private void setDeletePending(boolean pending) throws IOException {
            try (var info = new Memory(1)) {
                // FILE_DISPOSITION_INFO 的 DeleteFile 是单字节 BOOLEAN。
                info.setByte(0, (byte) (pending ? 1 : 0));
                Kernel32 kernel = Kernel32.INSTANCE;
                if (!kernel.SetFileInformationByHandle(handle, WinBase.FileDispositionInfo, info, new DWORD(info.size()))) {
                    throw new IOException("无法设置文件删除状态（Windows 错误 " + kernel.GetLastError() + "）");
                }
            }
        }

        private List<String> streamNames() throws IOException {
            Kernel32 kernel = Kernel32.INSTANCE;
            for (int size = 4096; size <= MAX_STREAM_INFO_BYTES; size *= 2) {
                try (var info = new Memory(size)) {
                    if (kernel.GetFileInformationByHandleEx(handle, WinBase.FileStreamInfo, info, new DWORD(size))) {
                        return parseStreamNames(info);
                    }
                    int code = kernel.GetLastError();
                    if (code != WinError.ERROR_MORE_DATA && code != WinError.ERROR_INSUFFICIENT_BUFFER) {
                        throw new IOException("无法核对原件的数据流（Windows 错误 " + code + "）");
                    }
                }
            }
            throw new IOException("原件的数据流列表过大，无法完整核对");
        }

        @Override
        public void close() {
            Kernel32.INSTANCE.CloseHandle(handle);
        }
    }

    private static List<String> parseStreamNames(Memory info) throws IOException {
        var names = new ArrayList<String>();
        for (long offset = 0; ; ) {
            int next = info.getInt(offset);
            int byteLength = info.getInt(offset + Integer.BYTES);
            if (byteLength <= 0 || byteLength % Native.WCHAR_SIZE != 0) {
                throw new IOException("Windows 返回了无法读取的数据流名称");
            }
            String name = new String(info.getCharArray(offset + STREAM_NAME_OFFSET, byteLength / Native.WCHAR_SIZE));
            if (!"::$DATA".equals(name)) {
                if (!name.startsWith(":") || !name.endsWith(":$DATA")) {
                    throw new IOException("发现无法核对的数据流");
                }
                names.add(name.substring(1, name.length() - ":$DATA".length()));
            }
            if (next == 0) {
                return names.stream().sorted().toList();
            }
            if (next < STREAM_NAME_OFFSET + byteLength) {
                throw new IOException("Windows 返回的数据流列表不完整");
            }
            offset += next;
        }
    }

    private static final class StreamLocks implements AutoCloseable {
        private final List<FileHandle> opened = new ArrayList<>();

        FileHandle open(Path path, String stream) throws IOException {
            return open(path, stream, WinNT.FILE_SHARE_READ | WinNT.FILE_SHARE_DELETE);
        }

        FileHandle open(Path path, String stream, int share) throws IOException {
            FileHandle file = WindowsFileMove.open(path, nativeName(path) + ":" + stream, WinNT.GENERIC_READ,
                    share);
            opened.add(file);
            return file;
        }

        @Override
        public void close() {
            opened.reversed().forEach(FileHandle::close);
        }
    }
}
