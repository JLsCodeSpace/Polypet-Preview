package cn.edu.buaa.soft.polypet.api.service.overlay;

import java.util.Objects;

/** 文字状态。进度为 -1 时隐藏进度条，其他值须在 0 到 1 之间。点击操作可为空。 */
public record OverlayStatus(String text, double progress, Runnable action) {
    /** 拒绝空白文字和非法进度。 */
    public OverlayStatus {
        if (Objects.requireNonNull(text).isBlank() ||
                (progress != -1 && !(progress >= 0 && progress <= 1))) {
            throw new IllegalArgumentException("状态文本或进度无效");
        }
    }
}
