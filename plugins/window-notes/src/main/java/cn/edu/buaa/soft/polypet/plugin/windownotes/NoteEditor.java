package cn.edu.buaa.soft.polypet.plugin.windownotes;

import cn.edu.buaa.soft.polypet.plugin.ui.WindowHeader;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.UUID;

import static cn.edu.buaa.soft.polypet.plugin.windownotes.NoteStyle.*;

/** 一份草稿对应一个编辑器。只有用户粘贴时读剪贴板，只有持久化成功后自动关窗。 */
final class NoteEditor {
    private final NotesSession session;
    private final Note original;
    private final TargetPicker target;
    private final TextArea text = new TextArea();
    private final Label message = label("", "warning");
    private final Label pictureHint = label("", "muted");
    private final ImageView preview = new ImageView();
    private final Button paste;
    private final Button remove;
    private final VBox root;
    private final Stage stage;
    private UUID imageId;
    private Image replacement;
    private boolean saving;

    NoteEditor(NotesSession session, Note original, Runnable onClosed) {
        this.session = session;
        this.original = original;
        String title = original == null ? "给当前窗口留言" : "编辑窗口便签";
        var top = WindowHeader.form(title, NOTE_ICON);
        target = new TargetPicker(session, original);
        text.setId("notes-text");
        text.setPromptText("回到这里时，你想提醒自己什么？");
        text.setWrapText(true);
        text.setPrefRowCount(5);
        text.setMinHeight(92);
        VBox.setVgrow(text, Priority.ALWAYS);
        paste = button(session, "粘贴截图", "flat", () -> paste(true));
        remove = button(session, "移除", "danger", () -> setImage(null));
        preview.setPreserveRatio(true);
        preview.setFitWidth(116);
        preview.setFitHeight(68);
        var placeholder = label("＋", "picture-placeholder");
        placeholder.visibleProperty().bind(preview.imageProperty().isNull());
        var frame = new StackPane(preview, placeholder);
        frame.setOnMouseClicked(event -> session.ui(() -> paste(true)));
        frame.getStyleClass().add("preview");
        frame.setPrefSize(126, 76);
        frame.setMinSize(126, 76);
        pictureHint.setWrapText(true);
        var instructions = new VBox(5, label("截图", "field-title"), pictureHint);
        HBox.setHgrow(instructions, Priority.ALWAYS);
        var attachment = row(12, frame, instructions, spacer(), paste, remove);
        var form = new VBox(12, target.node(), label("留言", "field-title"), text, attachment);
        form.getStyleClass().add("editor-form");
        var area = scroll(form);
        area.setFitToHeight(true);
        VBox.setVgrow(area, Priority.ALWAYS);
        message.setWrapText(true);
        message.setMinWidth(0);
        message.setMinHeight(Region.USE_PREF_SIZE);
        var save = button(session, "保存便签", "accent", this::save);
        save.setId("save-note");
        var bottom = row(10, message, spacer(), button(session, "取消", "flat", this::cancel), save);
        bottom.getStyleClass().add("notes-footer");
        root = new VBox(top, area, bottom);
        decorate(root, session.css(), "editor");
        stage = stage(title, root, 678, 566);
        stage.setOnHidden(event -> {
            preview.setImage(null);
            replacement = null;
            onClosed.run();
        });
        stage.setOnCloseRequest(event -> {
            if (saving) {
                event.consume();
            }
        });
        stage.getScene().addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);
        restore();
    }

    void show() {
        NoteStyle.show(stage);
        text.requestFocus();
    }

    void close() {
        stage.close();
    }

    private void cancel() {
        if (!saving) {
            close();
        }
    }

    private void onKey(KeyEvent event) {
        if (saving) {
            return;
        }
        if (event.isShortcutDown() && event.getCode() == KeyCode.V) {
            if (paste(false)) {
                event.consume();
            }
        } else if (event.isShortcutDown() && event.getCode() == KeyCode.ENTER) {
            event.consume();
            session.ui(this::save);
        } else if (event.getCode() == KeyCode.ESCAPE) {
            event.consume();
            cancel();
        }
    }

    private boolean paste(boolean explicit) {
        try {
            var clipboard = Clipboard.getSystemClipboard();
            if (!clipboard.hasImage()) {
                if (explicit) {
                    message.setText("剪贴板中没有图片，请先复制截图");
                }
                return false;
            }
            Image image = clipboard.getImage();
            NoteImages.validate(image);
            setImage(image);
            message.setText("");
        } catch (IllegalArgumentException invalid) {
            message.setText("截图无法读取，请确认单边不超过 8192，且不超过 1600 万像素");
        } catch (RuntimeException failure) {
            message.setText("剪贴板暂不可用，请重新复制后粘贴");
        }
        return true;
    }

    private void restore() {
        setImage(null);
        if (original != null) {
            text.setText(original.text());
            imageId = original.imageId();
            if (imageId != null) {
                pictureHint.setText("正在读取截图…");
                buttons();
                session.preview(imageId, image -> {
                    if (original.imageId().equals(imageId) && stage.isShowing()) {
                        preview.setImage(image);
                        pictureHint.setText(image == null ? "原截图缺失或损坏，请替换或移除" : "已附上截图，可按 Ctrl+V 替换");
                    }
                });
            }
        }
    }

    private void setImage(Image image) {
        replacement = image;
        imageId = image == null ? null : UUID.randomUUID();
        preview.setImage(image);
        pictureHint.setText(image == null ? "Ctrl+V 粘贴一张图片" : (int) image.getWidth() + " × " + (int) image.getHeight());
        buttons();
    }

    private void buttons() {
        paste.setText(imageId == null ? "粘贴截图" : "替换截图");
        remove.setVisible(imageId != null);
        remove.setManaged(imageId != null);
    }

    private void save() {
        if (saving || !stage.isShowing()) {
            return;
        }
        Note draft;
        try {
            var id = original == null ? UUID.randomUUID() : original.id();
            var status = original != null && original.status() == Note.Status.PAUSED ?
                    Note.Status.PAUSED : Note.Status.ACTIVE;
            draft = new Note(id, target.binding(), text.getText(), imageId, target.frequency(), status);
            if (draft.text().isBlank() && preview.getImage() == null) {
                throw new IllegalArgumentException("请等待截图加载，或替换无法读取的截图");
            }
        } catch (IllegalArgumentException invalid) {
            message.setText(invalid.getMessage());
            return;
        }
        saving = true;
        root.setDisable(true);
        message.setText("正在保存…");
        session.save(draft, replacement, error -> {
            saving = false;
            root.setDisable(false);
            if (error.isEmpty()) {
                close();
            } else {
                message.setText(error);
            }
        });
    }
}
