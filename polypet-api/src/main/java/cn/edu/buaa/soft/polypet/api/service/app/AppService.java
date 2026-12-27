package cn.edu.buaa.soft.polypet.api.service.app;

import cn.edu.buaa.soft.polypet.api.ServiceKey;
import java.nio.file.Path;

/**
 * 应用级操作（服务名 {@code app}），由内核提供。
 * 取名 {@code AppService} 是为了避免与 {@code javafx.application.Application} 冲突。
 */
public interface AppService {

    /** 服务键。 */
    ServiceKey<AppService> KEY = ServiceKey.of("app", AppService.class);

    /**
     * 请求正常退出：内核按顺序撤销全部条目（各插件借此保存数据），然后结束程序。
     * 本方法立即返回，可在任何线程调用；重复调用无副作用。
     */
    void exit();

    /** 数据根目录，如 {@code %APPDATA%\Polypet\}，可用于"打开数据目录"之类的操作。各插件自己的数据请用 {@code ctx.dataDir()}。 */
    Path homeDir();
}
