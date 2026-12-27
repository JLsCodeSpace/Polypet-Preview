package cn.edu.buaa.soft.polypet.plugin.petwindow;

import java.util.random.RandomGenerator;

/** 测试用随机数：区间取值总是返回下限，让眨眼的时机可以预测。 */
enum FixedRandom implements RandomGenerator {
    MINIMUM;

    @Override
    public long nextLong() {
        return 0;
    }

    @Override
    public long nextLong(long origin, long bound) {
        return origin;
    }
}
