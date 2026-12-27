package cn.edu.buaa.soft.polypet.demo;

import cn.edu.buaa.soft.polypet.api.Context;
import cn.edu.buaa.soft.polypet.api.Plugin;

/** 多态：通过同一 Plugin 接口制造可重复的启动故障，供开发演示验证错误隔离。 */
public final class DemoFault implements Plugin<Void> {

    /** 启动后直接报告可识别的演示故障。 */
    @Override
    public void apply(Context ctx, Void config) {
        throw new IllegalStateException("这是用于验证故障隔离和错误日志的演示异常");
    }
}
