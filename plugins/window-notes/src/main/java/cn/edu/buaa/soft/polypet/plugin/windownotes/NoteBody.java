package cn.edu.buaa.soft.polypet.plugin.windownotes;

import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import static cn.edu.buaa.soft.polypet.plugin.windownotes.NoteStyle.*;

/** 卡片与详情页共用的滚动正文。切页后丢弃上一页尚未返回的图片。 */
final class NoteBody {
    private final NotesSession session;
    private final Label text = label("", "body-text");
    private final ImageView image = new ImageView();
    private final Label status = label("", "muted");
    private final VBox column = new VBox(10);
    private final ScrollPane pane = scroll(column);
    private long revision;
    private boolean readable;

    NoteBody(NotesSession session) {
        this.session = session;
        text.setWrapText(true);
        text.setMinHeight(Region.USE_PREF_SIZE);
        text.setMaxWidth(Double.MAX_VALUE);
        status.setWrapText(true);
        image.setPreserveRatio(true);
        image.setSmooth(true);
        column.getStyleClass().add("note-body");
        column.setMinWidth(0);
        image.fitWidthProperty().bind(column.widthProperty().subtract(18));
        image.setOnMouseClicked(event -> {
            boolean zoom = pane.isFitToWidth();
            pane.setFitToWidth(!zoom);
            pane.setHbarPolicy(zoom ? ScrollPane.ScrollBarPolicy.AS_NEEDED : ScrollPane.ScrollBarPolicy.NEVER);
            column.setPrefWidth(zoom ? image.getImage().getWidth() + 18 : Region.USE_COMPUTED_SIZE);
        });
    }

    ScrollPane node() {
        return pane;
    }

    boolean readable() {
        return readable;
    }

    void clear() {
        revision++;
        readable = false;
        column.getChildren().clear();
        text.setText("");
        image.setImage(null);
    }

    void show(Note note, Runnable loaded) {
        clear();
        pane.setFitToWidth(true);
        pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        pane.setVvalue(0);
        pane.setHvalue(0);
        column.setPrefWidth(Region.USE_COMPUTED_SIZE);
        readable = !note.text().isBlank();
        if (readable) {
            text.setText(note.text());
            column.getChildren().add(text);
        }
        if (note.imageId() != null) {
            long request = revision;
            status.setText("正在读取截图…");
            column.getChildren().add(status);
            session.preview(note.imageId(), result -> {
                if (request != revision) {
                    return;
                }
                if (result == null) {
                    status.setText("截图缺失或损坏，可在编辑时替换");
                } else {
                    readable = true;
                    image.setImage(result);
                    image.setCursor(javafx.scene.Cursor.HAND);
                    column.getChildren().remove(status);
                    column.getChildren().add(image);
                }
                loaded.run();
            });
        }
    }
}
