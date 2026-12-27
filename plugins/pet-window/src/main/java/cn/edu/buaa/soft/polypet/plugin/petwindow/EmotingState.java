package cn.edu.buaa.soft.polypet.plugin.petwindow;

/**
 * 播放一次动作（如挥手），播完回到待机。新的动作或敲击会打断它（用 {@link BodyState} 的默认实现）。
 *
 * <p>{@code Pet.play} 承诺"播放一次"，所以即使角色包把这个动作标为循环，这里也只播一遍。
 *
 * @param clips  各动作的时间轴
 * @param action 正在播放的动作名
 * @param since  开始播放的时刻
 */
record EmotingState(Clips clips, String action, long since) implements BodyState {

    /**
     * @throws IllegalArgumentException 角色包没有这个动作
     */
    EmotingState {
        clips.get(action);
    }

    @Override
    public BodyState onTick(long now) {
        return now - since >= clips.get(action).length() ? new IdleState(clips, now) : this;
    }
}
