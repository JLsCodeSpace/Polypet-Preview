package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import javafx.event.EventHandler;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;

/** 在面板内处理文件剪贴板与清单选择的快捷键。 */
final class StagingShortcuts implements EventHandler<KeyEvent> {
    private static final KeyCombination COPY = new KeyCodeCombination(KeyCode.C, KeyCombination.CONTROL_DOWN);
    private static final KeyCombination PASTE = new KeyCodeCombination(KeyCode.V, KeyCombination.CONTROL_DOWN);
    private static final KeyCombination SELECT_ALL = new KeyCodeCombination(KeyCode.A, KeyCombination.CONTROL_DOWN);
    private final Context ctx;
    private final StagingTable table;
    private final StagingClipboard clipboard;

    StagingShortcuts(Context ctx, StagingTable table, StagingClipboard clipboard) {
        this.ctx = ctx;
        this.table = table;
        this.clipboard = clipboard;
    }

    /** 消费暂存区的快捷键并转交所选文件或剪贴板操作。 */
    @Override
    public void handle(KeyEvent event) {
        if (COPY.match(event)) {
            event.consume();
            var selected = table.selection();
            ctx.ui(() -> clipboard.copy(selected));
        } else if (PASTE.match(event)) {
            event.consume();
            ctx.ui(clipboard::paste);
        } else if (SELECT_ALL.match(event) && !table.getItems().isEmpty()) {
            event.consume();
            table.getSelectionModel().selectAll();
            table.requestFocus();
        } else if (event.getCode() == KeyCode.ESCAPE && !table.selection().isEmpty()) {
            event.consume();
            table.getSelectionModel().clearSelection();
        }
    }
}
