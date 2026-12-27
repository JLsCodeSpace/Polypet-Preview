package cn.edu.buaa.soft.polypet.plugin.petwindow;

import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;

/**
 * 待机：循环播放角色包的 {@code idle} 动作。所有转移都用 {@link BodyState} 的默认实现。
 *
 * @param clips 各动作的时间轴
 * @param since 进入待机的时刻
 */
record IdleState(Clips clips, long since) implements BodyState {

    @Override
    public String action() {
        return CharacterPack.IDLE;
    }
}
