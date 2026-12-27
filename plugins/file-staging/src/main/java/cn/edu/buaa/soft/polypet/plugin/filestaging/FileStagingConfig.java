package cn.edu.buaa.soft.polypet.plugin.filestaging;

/** 资料暂存区的入口设置。 */
public record FileStagingConfig(Boolean openOnClick) {
    /** 缺省时启用左键打开。 */
    public FileStagingConfig {
        openOnClick = openOnClick == null || openOnClick;
    }
}
