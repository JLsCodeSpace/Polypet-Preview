package cn.edu.buaa.soft.polypet.plugin.windownotes;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** 每条规则独立计算进入和离开。同一应用换标签不会重置应用级便签。只由界面线程驱动。 */
final class ReminderEngine {
    private enum Phase { WAIT_EXIT, ARMED, SHOWING, DISMISSED }

    private final Map<UUID, Visit> visits = new LinkedHashMap<>();
    private ForegroundWindowSource.Sample last;

    void load(Collection<Note> notes) {
        visits.clear();
        notes.forEach(note -> visits.put(note.id(), new Visit(note, Phase.ARMED)));
    }

    void saved(Note note) {
        // 在选择器中改选了另一个应用时，当前已明确处在范围外，下一次进入即可提醒。
        boolean outside = last != null && !note.binding().matches(last.window());
        visits.put(note.id(), new Visit(note, outside ? Phase.ARMED : Phase.WAIT_EXIT));
    }

    void remove(UUID id) {
        visits.remove(id);
    }

    List<Note> all() {
        return visits.values().stream().map(visit -> visit.note).toList();
    }

    Set<WindowSnapshot.Identity> instances() {
        return visits.values().stream().map(visit -> visit.note.binding().instance())
                .filter(Objects::nonNull).collect(Collectors.toUnmodifiableSet());
    }

    boolean expire(Set<WindowSnapshot.Identity> closed) {
        boolean changed = false;
        for (Visit visit : visits.values()) {
            var instance = visit.note.binding().instance();
            if (instance != null && closed.contains(instance)) {
                visit.note = visit.note.expire();
                visit.phase = Phase.WAIT_EXIT;
                changed = true;
            }
        }
        return changed;
    }

    void observe(ForegroundWindowSource.Sample sample) {
        if (sample.kind() == ForegroundWindowSource.Kind.IGNORED) {
            return;
        }
        if (sample.kind() == ForegroundWindowSource.Kind.UNKNOWN) {
            last = null;
            visits.values().forEach(visit -> visit.count = 0);
            return;
        }
        last = sample;
        visits.values().forEach(visit -> visit.observe(sample.window()));
    }

    List<Note> visible() {
        if (last == null) {
            return List.of();
        }
        return visits.values().stream().filter(Visit::visible).map(visit -> visit.note).toList();
    }

    void dismiss() {
        visits.values().stream().filter(Visit::visible).forEach(visit -> visit.phase = Phase.DISMISSED);
    }

    /** 卡片确认该页内容已展示后才消费单次便签。未翻到的页仍可在下次提醒。 */
    Note displayed(UUID id) {
        Visit visit = visits.get(id);
        if (last == null || visit == null || !visit.visible() || visit.note.frequency() != Note.Frequency.ONCE
                || visit.note.status() != Note.Status.ACTIVE) {
            return null;
        }
        visit.note = visit.note.withStatus(Note.Status.COMPLETED);
        return visit.note;
    }

    private static final class Visit {
        private Note note;
        private Phase phase;
        private boolean matched;
        private int count;

        Visit(Note note, Phase phase) {
            this.note = note;
            this.phase = phase;
        }

        void observe(WindowSnapshot window) {
            boolean matches = note.binding().matches(window);
            count = matched == matches ? Math.min(count + 1, 2) : 1;
            matched = matches;
            // 首次不匹配即隐藏。连续两次不匹配才重新允许提醒，防止快速切换重复弹出。
            if (count < 2) {
                return;
            }
            if (!matched) {
                phase = Phase.ARMED;
            } else if (phase == Phase.ARMED && note.status() == Note.Status.ACTIVE) {
                phase = Phase.SHOWING;
            }
        }

        boolean visible() {
            return matched && count >= 2 && phase == Phase.SHOWING;
        }
    }
}
