package cn.edu.buaa.soft.polypet.plugin.watcher;

/** 用户主动选中的短文本，仅在当前页面有效。 */
record PageTask(String name, String text, Status status) {
    enum Status { WATCHING, CHANGED, ACCEPTED, REJECTED, PARTIAL, JUDGE_ERROR, LOST, STOPPED }
    PageTask {
        if (name == null || name.isBlank() || name.length() > 80 || text == null || text.length() > 100
                || status == null || (name+text).chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("网页状态无效");
    }
}
