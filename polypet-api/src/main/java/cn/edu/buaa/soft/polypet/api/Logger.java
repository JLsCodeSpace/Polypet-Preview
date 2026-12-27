package cn.edu.buaa.soft.polypet.api;

/**
 * 插件专用的日志接口，由 {@link Context#logger()} 取得。
 *
 * <p>内核的实现会自动在每条日志前加上条目 id，并把 {@code error} 写入 {@code error.log}。
 * 所有方法线程安全，可在任何线程调用，不会抛异常。
 *
 * <p><b>隐私：</b>不得记录用户按下的具体键值，不得记录 API Key 等密钥。
 */
public interface Logger {

    /** 记录一般信息，如"已加载角色包 shi-xiao-xin"。 */
    void info(String message);

    /** 记录可以自行恢复的问题，如"位置文件不存在，使用默认位置"。 */
    void warn(String message);

    /** 记录可以自行恢复的问题，并附上原因。 */
    void warn(String message, Throwable error);

    /** 记录插件无法完成某项操作的错误；会写入 {@code error.log}。 */
    void error(String message, Throwable error);
}
