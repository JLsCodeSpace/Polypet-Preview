package cn.edu.buaa.soft.polypet.api.service.overlay;

import javafx.scene.Node;
import java.util.Objects;
import java.util.function.Supplier;

/** 按节点的 min/pref 尺寸布局。优先级越大越先安排。工厂由贡献者的 UI 队列调用。 */
public record CardSpec(String title, Supplier<Content> factory, int priority, boolean follow) {
    /** 根节点须独占且没有父节点，拖动区域可为空，拖动以外的手势归内容所有。 */
    public record Content(Node root, Node grip) {
        /** 需要一个独立的根节点。 */
        public Content { Objects.requireNonNull(root); }
    }

    /** 需要可供折叠和重新打开的标题。 */
    public CardSpec {
        if (Objects.requireNonNull(title).isBlank()) throw new IllegalArgumentException("缺少卡片名称");
        Objects.requireNonNull(factory);
    }
}
