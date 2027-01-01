package com.finance.util;

import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.util.Callback;
import javafx.util.Duration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.function.Predicate;

/** Mouse over a table row: a tooltip lists the row's values one below the other ("Name: ..."). */
public final class RowDetails {
    private RowDetails() {}

    /** For a table whose first column is SL (left out). */
    public static <S> void install(TableView<S> table) {
        install(table, 1, item -> true);
    }

    /** Keeps the table's own row factory; only rows that pass the filter get the tooltip. */
    public static <S> void install(TableView<S> table, int firstColumn, Predicate<S> filter) {
        if (table == null) return;
        Callback<TableView<S>, TableRow<S>> own = table.getRowFactory();
        table.setRowFactory(t -> {
            TableRow<S> row = own != null ? own.call(t) : new TableRow<>();
            Tooltip tip = new Tooltip();
            tip.setShowDelay(Duration.millis(300));
            tip.setShowDuration(Duration.INDEFINITE);
            tip.setOnShowing(e -> {
                if (row.getItem() != null) tip.setText(describe(t, row.getItem(), firstColumn));
            });
            row.itemProperty().addListener((o, was, item) -> {
                if (item == null || !filter.test(item)) {
                    row.setTooltip(null);
                } else {
                    tip.setText(describe(t, item, firstColumn));
                    row.setTooltip(tip);
                }
            });
            return row;
        });
    }

    private static <S> String describe(TableView<S> table, S item, int firstColumn) {
        StringBuilder text = new StringBuilder();
        for (int i = firstColumn; i < table.getColumns().size(); i++) {
            TableColumn<S, ?> column = table.getColumns().get(i);
            if (!column.isVisible()) continue;
            Object value = column.getCellData(item);
            String shown = value instanceof BigDecimal ? UiFormat.number((BigDecimal) value)
                    : value instanceof LocalDate ? UiFormat.date((LocalDate) value)
                    : value == null || value.toString().isEmpty() ? "—" : value.toString();
            if (text.length() > 0) text.append('\n');
            text.append(column.getText()).append(": ").append(shown);
        }
        return text.toString();
    }
}
