package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.api.Disposable;
import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;

import static cn.edu.buaa.soft.polypet.plugin.windownotes.NoteStyle.*;

/** 只维护当前页和可读回执。窗口、拖动、定位均归浮层管理器。 */
final class NoteCard {
    private static final double WIDTH = 332;
    private static final double HEIGHT = 254;

    private final NotesSession session;
    private CardHandle handle;
    private Disposable confirmation = () -> {};
    private final javafx.scene.layout.HBox grip;
    private final Label title = label("", "card-title");
    private final Label index = label("", "muted");
    private final Label message = label("", "warning");
    private final VBox root = new VBox(9);
    private final Button previous;
    private final Button next;
    private final NoteBody body;
    private List<Note> pages = List.of();
    private int page;
    private long pageVersion;
    private boolean styled;

    NoteCard(NotesSession session) {
        this.session = session;
        body = new NoteBody(session);
        title.setMinWidth(0);
        title.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.layout.HBox.setHgrow(title, Priority.ALWAYS);
        grip = row(9, icon(), title);
        grip.getStyleClass().add("grip");
        previous = button(session, "‹", "pager", () -> turn(-1));
        next = button(session, "›", "pager", () -> turn(1));
        previous.setAccessibleText("上一条");
        next.setAccessibleText("下一条");
        var footer = row(7, previous, index, next, spacer(), button(session, "本次收起", "accent", this::dismiss));
        VBox.setVgrow(body.node(), Priority.ALWAYS);
        message.setWrapText(true);
        warning("");
        root.getChildren().addAll(grip, body.node(), message, footer);
        root.setPrefSize(WIDTH, HEIGHT);
        root.setMinSize(284, 182);
        root.setMaxSize(WIDTH, HEIGHT);
        grip.getChildren().add(button(session, "跟随", "pager", () -> handle.follow()));
    }

    void attach(OverlayScope scope, String key) {
        handle=scope.showCard(key,new CardSpec("窗口便签",()-> new CardSpec.Content(root,grip),65,true));
        handle.onStateChanged(state -> {
            confirmation.dispose();
            if (state==OverlayState.VISIBLE) acknowledge();
        });
    }

    private void dismiss() {
        if (handle.state()==OverlayState.DISPOSED) return;
        handle.hide();
        session.dismiss();
    }

    void render(List<Note> notes) {
        if (notes.equals(pages)) return;
        if (!styled) {
            decorate(root, session.css(), "note-card");
            styled = true;
        }
        Note old = pages.isEmpty() ? null : pages.get(page);
        pages = notes;
        page = 0;
        for (int i = 0; old != null && i < pages.size(); i++) {
            if (pages.get(i).id().equals(old.id())) {
                page = i;
                break;
            }
        }
        showPage(!pages.get(page).equals(old));
    }

    void close() {
        confirmation.dispose();
        handle.dispose();
        pages = List.of();
        pageVersion++;
        body.clear();
        warning("");
    }

    void warning(String text) {
        message.setText(text);
        message.setVisible(!text.isEmpty());
        message.setManaged(!text.isEmpty());
    }

    private void turn(int delta) {
        if (!pages.isEmpty() && handle.state()!=OverlayState.DISPOSED) {
            page = Math.floorMod(page + delta, pages.size());
            showPage(true);
        }
    }

    private void showPage(boolean changed) {
        Note note = pages.get(page);
        title.setText(note.binding().summary());
        index.setText((page + 1) + " / " + pages.size());
        previous.setDisable(pages.size() < 2);
        next.setDisable(pages.size() < 2);
        if (changed) {
            pageVersion++;
            body.show(note, handle::refresh);
            handle.refresh();
        }
    }

    private void acknowledge() {
        if (pages.isEmpty() || !body.readable() || handle.state()!=OverlayState.VISIBLE) return;
        Note note = pages.get(page);
        if (note.frequency() != Note.Frequency.ONCE || note.status()!=Note.Status.ACTIVE) return;
        long current = pageVersion;
        confirmation = session.confirm(note, () -> current == pageVersion
                && handle.state() == OverlayState.VISIBLE && body.readable());
    }
}
