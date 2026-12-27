package cn.edu.buaa.soft.polypet.plugin.filestaging;

import cn.edu.buaa.soft.polypet.api.Context;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.control.TableRow;
import javafx.scene.input.DragEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.TransferMode;

import java.util.List;

/** 在 JavaFX 拖动手势中把已选文件路径交给系统。 */
final class StagingDrag {
    private final Context ctx;
    private final StagingTable table;
    private final StagingSession session;
    private final EventHandler<MouseEvent> dragged = this::prepare;
    private final EventHandler<MouseEvent> released = this::release;
    private Preparation preparation;
    private Gesture gesture;

    StagingDrag(Context ctx, StagingTable table, StagingSession session) {
        this.ctx = ctx;
        this.table = table;
        this.session = session;
        table.addEventFilter(MouseEvent.MOUSE_DRAGGED, dragged);
        table.addEventFilter(MouseEvent.MOUSE_RELEASED, released);
        table.setOnDragDetected(this::start);
        table.setOnDragDone(this::finish);
    }

    void close() {
        table.removeEventFilter(MouseEvent.MOUSE_DRAGGED, dragged);
        table.removeEventFilter(MouseEvent.MOUSE_RELEASED, released);
        table.setOnDragDetected(null);
        table.setOnDragDone(null);
        preparation = null;
        gesture = null;
    }

    private void prepare(MouseEvent event) {
        if (!event.isPrimaryButtonDown() || !session.canDrag() || gesture != null) {
            return;
        }
        if (preparation == null) {
            int index = rowIndex(event.getTarget() instanceof Node target ? target : null);
            if (index < 0) {
                return;
            }
            var selection = table.getSelectionModel();
            if (!selection.isSelected(index)) {
                selection.clearAndSelect(index);
            }
            List<StagingRow> rows = table.selection();
            var request = new Preparation(rows.stream().map(StagingRow::entry).toList(), session.preferences().drag());
            preparation = request;
            if (!session.prepareFiles(rows, request.mode == StagingPreferences.Output.MOVE, selected -> {
                if (preparation == request) {
                    request.files = selected;
                }
            })) {
                preparation = null;
                return;
            }
        }
        if (preparation.files == null) {
            // 保留本次手势，让核对后的下一次拖动事件再生成 DRAG_DETECTED。
            preparation.delayed |= event.isDragDetect();
            event.setDragDetect(false);
        }
    }

    private void release(MouseEvent event) {
        if (event.getButton() != MouseButton.PRIMARY) {
            return;
        }
        Preparation previous = preparation;
        preparation = null;
        if (previous != null && previous.delayed && previous.files == null) {
            ctx.ui(() -> session.panelFeedback("文件尚未核对完，请稍后再拖一次"));
        }
    }

    private void start(MouseEvent event) {
        Preparation ready = preparation;
        preparation = null;
        if (ready == null || ready.files == null || !session.canDrag()) {
            return;
        }
        if (ready.mode != session.preferences().drag()
                || !ready.entries.equals(table.selection().stream().map(StagingRow::entry).toList())) {
            ctx.ui(() -> session.panelFeedback("选择或拖出方式已变化，请重新拖出"));
            return;
        }
        try {
            StagingFileSelection selected = ready.files;
            if (!selected.unavailable().isEmpty()) {
                ctx.ui(() -> session.panelFeedback("以下文件暂时无法按当前模式拖出\n"
                        + String.join("\n", selected.unavailable())));
                return;
            }
            TransferMode transfer = ready.mode == StagingPreferences.Output.MOVE ? TransferMode.MOVE : TransferMode.COPY;
            if (!selected.files().isEmpty() && table.startDragAndDrop(transfer).setContent(selected.content())) {
                gesture = new Gesture(selected.rows(), selected.files().size(), ready.mode);
                event.consume();
            }
        } catch (RuntimeException failure) {
            session.fail("开始拖出", failure);
        }
    }

    private int rowIndex(Node node) {
        while (node != null && node != table) {
            if (node instanceof TableRow<?> row && row.getTableView() == table && !row.isEmpty()) {
                return row.getIndex();
            }
            node = node.getParent();
        }
        return -1;
    }

    private void finish(DragEvent event) {
        Gesture ended = gesture;
        gesture = null;
        if (ended != null) {
            TransferMode completed = event.getTransferMode();
            ctx.ui(() -> session.finishDrag(ended.rows(), ended.fileCount(), ended.mode(), completed));
            event.consume();
        }
    }

    private record Gesture(List<StagingRow> rows, int fileCount, StagingPreferences.Output mode) {
    }

    private static final class Preparation {
        private final List<StagedEntry> entries;
        private final StagingPreferences.Output mode;
        private StagingFileSelection files;
        private boolean delayed;

        Preparation(List<StagedEntry> entries, StagingPreferences.Output mode) {
            this.entries = entries;
            this.mode = mode;
        }
    }
}
