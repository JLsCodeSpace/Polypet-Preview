package cn.edu.buaa.soft.polypet.plugin.character;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;

import java.io.IOException;

/**
 * 角色包插件：按配置读取插件 jar 内的精灵图和动作表，提供 {@code character} 服务和这个角色专属的服务。
 *
 * <p>按 {@link CharacterPack} 的约定，图片在 {@code apply} 里加载完才提供服务。加载失败时 {@code apply} 抛出异常，
 * 本条目进入"故障"，故障原因就是 {@link PackLoader} 给出的说明；桌宠窗口则停在"等待 character"。
 * 换一个角色只需在配置里写另一个包名，或者往 {@code packs/} 里加一套精灵图和动作表，不用改代码。
 */
public final class CharacterPlugin implements Plugin<CharacterConfig> {

    @Override
    public void apply(Context ctx, CharacterConfig config) throws IOException {
        String pack = (config == null ? new CharacterConfig(null) : config).pack();
        CharacterPack character = PackLoader.bundled().load(pack);
        ctx.provide(CharacterPack.KEY, character);
        ctx.provide(CharacterPack.keyOf(pack), character);
        ctx.logger().info("已加载角色包 " + pack + "（" + character.displayName() + "）");
    }
}
