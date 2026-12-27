package cn.edu.buaa.soft.polypet.api.service.overlay;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.ServiceKey;
import javafx.stage.Window;
import java.util.function.Consumer;

/** 桌宠旁的展示服务。可从任意线程提交，窗口由服务在界面线程维护。 */
public interface PetOverlay {
    /** 只在展示条目的清单中注入此服务。 */
    ServiceKey<PetOverlay> KEY = ServiceKey.of("pet-overlay", PetOverlay.class);

    /** 每次启用新建一个作用域。传入贡献者的 ctx::ui，将返回值交给 ctx.track。 */
    OverlayScope open(String entryId, Consumer<Runnable> ui);

    /** 额外登记要避让的窗口。与自动观察按身份去重，隐藏时不占用位置。 */
    Disposable registerAvoidance(Window window);
}
