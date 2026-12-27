package cn.edu.buaa.soft.polypet.api.service.character;

/**
 * 可选的实时绘制能力。仍提供完整动画表，供窗口计算时长和回退。
 * 普通精灵图角色只需实现 CharacterPack。
 */
public interface RealtimeCharacterPack extends CharacterPack {
    /** 在 JavaFX 线程为每个窗口创建独立实例。创建失败时窗口改用精灵图。 */
    CharacterRenderer createRenderer();
}
