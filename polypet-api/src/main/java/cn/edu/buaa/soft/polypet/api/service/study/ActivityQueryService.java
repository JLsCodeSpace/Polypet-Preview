package cn.edu.buaa.soft.polypet.api.service.study;

import cn.edu.buaa.soft.polypet.api.ServiceKey;
import java.util.List;

/** 按分钟读取不可变汇总。时间均为 Unix 毫秒，区间左闭右开。 */
public interface ActivityQueryService {
    /** 供插件清单和运行时按同一名称绑定。 */
    ServiceKey<ActivityQueryService> KEY = ServiceKey.of("activity", ActivityQueryService.class);

    /**
     * 按分钟和任务归属累计次数。
     * @param minute 整分钟起点
     * @param session 任务 ID，空串表示普通活动
     * @param keyboard 键盘次数
     * @param mouse 鼠标次数
     */
    record Bucket(long minute, String session, long keyboard, long mouse) {
        /** 拒绝无归属标记、非整分钟或负计数的记录。 */
        public Bucket {
            if (session == null || minute % 60000 != 0 || keyboard < 0 || mouse < 0) {
                throw new IllegalArgumentException("活动统计无效");
            }
        }
    }

    /**
     * 采集覆盖，即使没有输入也计入。
     * @param start 开始时间（含）
     * @param end 结束时间（不含）
     */
    record Range(long start, long end) {
        /** 拒绝倒置的覆盖区间。 */
        public Range {
            if (end < start) throw new IllegalArgumentException("采集区间倒置");
        }
    }

    /**
     * 一次查询的不可变结果。
     * @param buckets 区间内的统计桶
     * @param ranges 相交的完整覆盖区间
     * @param paused 用户是否暂停
     * @param online 输入源是否连接
     * @param warning 保存警告，无警告时为空串
     */
    record Data(List<Bucket> buckets, List<Range> ranges, boolean paused, boolean online, String warning) {
        /** 复制集合以免读者观察到后续采集，兼容缺少警告的旧快照。 */
        public Data {
            buckets = List.copyOf(buckets);
            ranges = List.copyOf(ranges);
            warning = warning == null ? "" : warning;
        }
    }

    /**
     * 查询指定区间，起止相同返回空结果。
     * @param from 起点（含）
     * @param to 终点（不含）
     * @return 起点落在查询区间的桶及相交的完整覆盖区间
     * @throws IllegalArgumentException 起止倒置
     */
    Data read(long from, long to);

    /**
     * 直接读取用户设置，无需扫描历史。
     * @return 是否暂停采集，独立于输入源是否在线
     */
    boolean paused();
}
