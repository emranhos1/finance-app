package com.finance.controller;

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.DateCell;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.skin.DatePickerSkin;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Date range picker on one DatePicker calendar. One click then close means a single day. */
public class DateRangeField extends Button {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String PROMPT = "Select dates  ▾";

    private final DatePicker calendarSource = new DatePicker();
    private final Popup popup = new Popup();
    private final Label hint = new Label();
    private final Node calendar;
    private LocalDate start;
    private LocalDate end;
    private Runnable onChange = () -> { };

    public DateRangeField() {
        setText(PROMPT);
        getStyleClass().add("date-range-field");
        setMinWidth(210);

        calendarSource.setShowWeekNumbers(false);
        // the day cell factory must be set BEFORE the calendar is built, or its cells never use it
        calendarSource.setDayCellFactory(dp -> new DateCell() {
            @Override
            public void updateItem(LocalDate item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("date-range-in-range", "date-range-edge");
                if (empty || item == null || start == null) return;
                LocalDate last = end != null ? end : start;
                if (item.isBefore(start) || item.isAfter(last)) return;
                getStyleClass().add("date-range-in-range");
                if (item.equals(start) || item.equals(last)) getStyleClass().add("date-range-edge");
            }
        });
        calendar = new DatePickerSkin(calendarSource).getPopupContent();
        hint.getStyleClass().add("date-range-hint");
        VBox box = new VBox(hint, calendar);
        box.getStyleClass().add("date-range-popup");
        popup.getContent().add(box);
        popup.setAutoHide(true);
        popup.setOnHidden(e -> {
            if (start != null && end == null) { end = start; refresh(); onChange.run(); }
        });

        calendarSource.valueProperty().addListener((obs, oldV, picked) -> {
            if (picked == null) return;
            if (start == null || end != null || picked.isBefore(start)) {
                start = picked;
                end = null;
                refresh();
            } else {
                end = picked;
                refresh();
                popup.hide();
                onChange.run();
            }
            // clear so the same day can be clicked again
            Platform.runLater(() -> calendarSource.setValue(null));
        });

        setOnAction(e -> {
            if (popup.isShowing()) { popup.hide(); return; }
            refresh();
            Bounds b = localToScreen(getBoundsInLocal());
            popup.show(this, b.getMinX(), b.getMaxY());
        });
        refresh();
    }

    public LocalDate getStart() { return start; }

    public LocalDate getEnd() { return end != null ? end : start; }

    public void setOnChange(Runnable onChange) { this.onChange = onChange != null ? onChange : () -> { }; }

    public void setRange(LocalDate start, LocalDate end) {
        this.start = start;
        this.end = end;
        refresh();
    }

    public void clear() {
        start = null;
        end = null;
        refresh();
    }

    private void refresh() {
        if (start == null) setText(PROMPT);
        else if (end == null || end.equals(start)) setText(start.format(FMT));
        else setText(start.format(FMT) + " - " + end.format(FMT));

        hint.setText(start == null || end != null ? "Click the first day" : "Now click the last day");

        // redraw the cells that are already on screen so they pick up the new range
        calendar.lookupAll(".day-cell").forEach(n -> {
            if (n instanceof DateCell c) c.updateItem(c.getItem(), c.isEmpty());
        });
    }
}
