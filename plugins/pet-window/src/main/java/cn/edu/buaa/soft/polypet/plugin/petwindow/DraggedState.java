package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;

/**
 * 被拖动中：照常播放待机动作，但不理会敲击和表情，松手后回到待机。
 *
 * @param clips 各动作的时间轴
 * @param since 开始拖动的时刻
 */
record DraggedState(Clips clips, long since) implements BodyState {

    @Override
    public String action() {
        return CharacterPack.IDLE;
    }

    @Override
    public BodyState onTap(long now) {
        return this;
    }

    @Override
    public BodyState onPlay(String action, long now) {
        return this;
    }

    @Override
    public BodyState onDragStart(long now) {
        return this;
    }

    @Override
    public BodyState onDragEnd(long now) {
        return new IdleState(clips, now);
    }
}
