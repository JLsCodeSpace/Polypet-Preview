package cn.edu.buaa.soft.polypet.plugin.petwindow;

/** 外部拖放悬停时播放一次指定动作，保留最后的完整画面，直到悬停结束。 */
record HeldPoseState(Clips clips, String action, long since) implements BodyState {
    @Override
    public int frame(long now) {
        return clips.get(action).heldFrameAt(now - since);
    }

    @Override
    public boolean allowsBlink() {
        return false;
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
    public BodyState onHold(String action, long now) {
        return this;
    }

    @Override
    public BodyState onHoldEnd(long now) {
        return new IdleState(clips, now);
    }
}
