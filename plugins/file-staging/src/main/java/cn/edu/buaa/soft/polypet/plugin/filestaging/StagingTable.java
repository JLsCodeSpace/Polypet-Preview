package cn.edu.buaa.soft.polypet.plugin.filestaging;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** 暂存清单的列、空列表提示和状态显示。 */
final class StagingTable extends TableView<StagingRow> {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private final ObservableList<StagingRow> rows = FXCollections.observableArrayList();

    StagingTable() {
        getStyleClass().add("file-table");
        getColumns().add(column("文件名", 340, 140, StagingIcon.FILE, row -> row.entry().name()));
        getColumns().add(column("加入时间", 176, 158, null,
                row -> TIME.format(Instant.ofEpochMilli(row.entry().addedAt()))));
        getColumns().add(statusColumn());
        setColumnResizePolicy(CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        SortedList<StagingRow> sorted = new SortedList<>(rows);
        sorted.comparatorProperty().bind(comparatorProperty());
        setItems(sorted);

        Label title = new Label("还没有暂存文件");
        title.getStyleClass().add("empty-title");
        Label hint = new Label("把文件拖给桌宠，或按 Ctrl+V 粘贴文件或截图");
        hint.getStyleClass().add("empty-hint");
        VBox empty = new VBox(8, StagingIcon.INBOX.draw(), title, hint);
        empty.getStyleClass().add("empty-list");
        empty.setAlignment(Pos.CENTER);
        setPlaceholder(empty);
    }

    List<StagingRow> selection() {
        return getSelectionModel().getSelectedItems().stream().filter(Objects::nonNull).toList();
    }

    void render(List<StagingRow> updated) {
        if (rows.equals(updated)) {
            return;
        }
        Set<UUID> selected = new HashSet<>();
        selection().forEach(row -> selected.add(row.entry().id()));
        StagingRow focused = getFocusModel().getFocusedItem();
        rows.setAll(updated);
        getSelectionModel().clearSelection();
        int focusedIndex = -1;
        for (int index = 0; index < getItems().size(); index++) {
            UUID id = getItems().get(index).entry().id();
            if (selected.contains(id)) {
                getSelectionModel().select(index);
            }
            if (focused != null && focused.entry().id().equals(id)) {
                focusedIndex = index;
            }
        }
        if (focusedIndex >= 0) {
            getFocusModel().focus(focusedIndex);
        }
    }

    private static TableColumn<StagingRow, String> column(String title, double width, double minimum, StagingIcon icon,
                                                        Function<StagingRow, String> value) {
        TableColumn<StagingRow, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setMinWidth(minimum);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setCellFactory(ignored -> new TableCell<>() {
            private final Tooltip fullText = new Tooltip();
            private final SVGPath graphic = icon == null ? null : icon.draw();

            {
                getStyleClass().add(icon == null ? "file-time" : "file-name");
                setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
                textTruncatedProperty().addListener((observable, before, truncated) ->
                        setTooltip(truncated ? fullText : null));
            }

            @Override
            protected void updateItem(String text, boolean empty) {
                super.updateItem(text, empty);
                fullText.setText(text);
                setText(empty ? null : text);
                setGraphic(empty ? null : graphic);
                setTooltip(!empty && isTextTruncated() ? fullText : null);
            }
        });
        return column;
    }

    private static TableColumn<StagingRow, FileStatus> statusColumn() {
        TableColumn<StagingRow, FileStatus> column = new TableColumn<>("状态");
        column.setMinWidth(128);
        column.setPrefWidth(128);
        column.setComparator(Comparator.comparing(FileStatus::label));
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().status()));
        column.setCellFactory(ignored -> new TableCell<>() {
            private final Circle dot = new Circle(3.5);
            private String statusClass;

            @Override
            protected void updateItem(FileStatus status, boolean empty) {
                super.updateItem(status, empty);
                if (statusClass != null) {
                    getStyleClass().remove(statusClass);
                    statusClass = null;
                }
                if (!empty && status != null) {
                    statusClass = "status-" + status.name().toLowerCase(Locale.ROOT).replace('_', '-');
                    getStyleClass().add(statusClass);
                    setText(status.label());
                    setGraphic(dot);
                } else {
                    setText(null);
                    setGraphic(null);
                }
            }
        });
        return column;
    }
}
