package cn.edu.buaa.soft.polypet.plugin.windownotes;

import java.util.Objects;
import java.util.UUID;

/** 不可变便签。替换图片时分配新图片 ID，旧图一直保留到清单提交成功。 */
record Note(UUID id, Binding binding, String text, UUID imageId, Frequency frequency, Status status) {
    enum Frequency {
        ALWAYS("每次回来"), ONCE("仅下次回来");

        private final String label;

        Frequency(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    enum Status { ACTIVE, PAUSED, COMPLETED }

    Note {
        Objects.requireNonNull(id);
        Objects.requireNonNull(binding);
        Objects.requireNonNull(frequency);
        Objects.requireNonNull(status);
        if (text.isBlank() && imageId == null) {
            throw new IllegalArgumentException("请写下文字或粘贴一张截图");
        }
        if (text.length() > 20_000) {
            throw new IllegalArgumentException("文字超过 20,000 字符，请拆成两条便签");
        }
        if (status == Status.COMPLETED && frequency != Frequency.ONCE) {
            throw new IllegalArgumentException("只有单次便签可标为已完成");
        }
    }

    Note withStatus(Status updated) {
        return new Note(id, binding, text, imageId, frequency, updated);
    }

    Note expire() {
        return new Note(id, new Binding(binding.scope(), binding.executable(), binding.keyword(), null),
                text, imageId, frequency, status);
    }

    String stateLabel() {
        if (status == Status.COMPLETED) {
            return "已完成";
        }
        if (binding.expired()) {
            return "需改绑";
        }
        return status == Status.PAUSED ? "已暂停" : frequency.toString();
    }
}
