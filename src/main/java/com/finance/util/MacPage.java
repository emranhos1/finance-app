package com.finance.util;

import com.finance.theme.ThemeManager;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

/** The shared pieces of a "form card + table card" page in the Mac theme (styles: ".mac-page" in mac.css). */
public final class MacPage {
    private MacPage() {}

    public static boolean active() {
        return "mac".equals(ThemeManager.getCurrent().getId());
    }

    /**
     * Transaction page: the inner tabs (Record Transaction / Categories ...) move up into the row of the outer tabs, so
     * the form and the table start higher. The inner TabPane's own header is hidden; the pill follows the outer tab.
     */
    public static void liftInnerTabs(Parent view) {
        if (!(view instanceof VBox)) return;
        VBox page = (VBox) view;
        if (page.getChildren().size() != 1 || !(page.getChildren().get(0) instanceof TabPane)) return;
        TabPane outer = (TabPane) page.getChildren().get(0);
        List<TabPane> inners = new ArrayList<>();
        for (Tab tab : outer.getTabs()) {
            TabPane inner = null;
            if (tab.getContent() instanceof Pane) {
                for (Node child : ((Pane) tab.getContent()).getChildren()) {
                    if (child instanceof TabPane) inner = (TabPane) child;
                }
            }
            if (inner != null) inner.getStyleClass().add("lifted-tabs");
            inners.add(inner);
        }

        HBox pill = new HBox(2);
        pill.getStyleClass().add("sub-tabs");
        pill.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane stack = new StackPane();
        page.getChildren().remove(outer);
        VBox.setVgrow(stack, Priority.ALWAYS);
        stack.getChildren().addAll(outer, pill);
        page.getChildren().add(stack);
        StackPane.setAlignment(pill, Pos.TOP_LEFT);
        StackPane.setMargin(pill, new Insets(0, 0, 0, 416));

        Runnable show = () -> {
            int at = outer.getSelectionModel().getSelectedIndex();
            fill(pill, at < 0 ? null : inners.get(at));
        };
        outer.getSelectionModel().selectedIndexProperty().addListener((o, a, b) -> show.run());
        // the page itself can switch the inner tab too (N17 shortcut buttons): the pill follows
        for (TabPane inner : inners) {
            if (inner != null) inner.getSelectionModel().selectedIndexProperty().addListener((o, a, b) -> show.run());
        }
        show.run();
    }

    private static void fill(HBox pill, TabPane inner) {
        pill.getChildren().clear();
        pill.setVisible(inner != null);
        if (inner == null) return;
        for (Tab tab : inner.getTabs()) {
            Button button = new Button(tab.getText());
            button.getStyleClass().add("sub-tab");
            button.setFocusTraversable(false);
            button.setOnAction(e -> inner.getSelectionModel().select(tab));
            // by index: Tab.isSelected() is still the old value while the index listener runs
            if (pill.getChildren().size() == inner.getSelectionModel().getSelectedIndex()) button.getStyleClass().add("sub-tab-selected");
            pill.getChildren().add(button);
        }
    }

    /** The form card ends level with the bottom of the table card beside it (not at the bottom of the window). */
    public static void endFormAt(Node firstFormField, VBox tableColumn) {
        if (!(firstFormField.getParent() instanceof VBox)) return;
        VBox form = (VBox) firstFormField.getParent();
        if (!(form.getParent() instanceof HBox)) return;
        ((HBox) form.getParent()).setFillHeight(false);
        form.setMaxHeight(Region.USE_PREF_SIZE);
        form.minHeightProperty().bind(tableColumn.heightProperty());
    }

    /** Puts a table and the paging row under it (and anything given above them) into one card. */
    public static void card(TableView<?> table, Node... above) {
        if (table == null || !(table.getParent() instanceof VBox)) return;
        VBox column = (VBox) table.getParent();
        int at = column.getChildren().indexOf(table);
        if (at + 1 >= column.getChildren().size() || !(column.getChildren().get(at + 1) instanceof HBox)) return;
        Node pager = column.getChildren().get(at + 1);
        VBox card = new VBox(4);
        card.getStyleClass().add("table-card");
        column.getChildren().removeAll(table, pager);
        for (Node n : above) {
            at = Math.min(at, column.getChildren().indexOf(n));
            column.getChildren().remove(n);
            card.getChildren().add(n);
        }
        card.getChildren().addAll(table, pager);
        column.getChildren().add(at, card);
    }

    /** A little more room between the last field and the form buttons. */
    public static void lowerButtons(Node... buttons) {
        for (Node n : buttons) if (n != null) VBox.setMargin(n, new Insets(22, 0, 0, 0));
    }

    /** SL: only as wide as three digits, numbered by the row on screen (stays 1, 2, 3 after sorting). */
    public static <S> void serial(TableColumn<S, Long> column, IntSupplier before) {
        column.setMinWidth(40);
        column.setMaxWidth(40);
        column.setSortable(false); // a sort arrow would push "SL" out of the narrow column
        column.setCellFactory(col -> new TableCell<S, Long>() {
            @Override
            protected void updateItem(Long item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : String.valueOf(before.getAsInt() + getIndex() + 1));
            }
        });
    }

    /** The bold name column; bold Bangla would show as empty boxes, so Bangla names use the normal weight. */
    public static <S> void name(TableColumn<S, String> column) {
        column.getStyleClass().add("name-column");
        column.setCellFactory(col -> {
            TableCell<S, String> cell = new TableCell<S, String>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty ? null : item);
                }
            };
            BanglaFont.apply(cell);
            return cell;
        });
    }

    /** Columns where an empty value ("—") is grey. */
    @SafeVarargs
    public static <S> void muted(TableColumn<S, String>... columns) {
        for (TableColumn<S, String> column : columns) {
            column.setCellFactory(col -> new TableCell<S, String>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty ? null : item);
                    getStyleClass().remove("muted");
                    if (!empty && "—".equals(item)) getStyleClass().add("muted");
                }
            });
        }
    }

    /**
     * The columns after SL share the table width by weight; 58 = SL plus a scroll bar. Widths are multiples of 4 so
     * they are whole screen pixels at 125% / 150%: with fractions the titles drift away from their values.
     */
    public static void shareWidth(TableView<?> table, double[] weights, TableColumn<?, ?>... columns) {
        shareWidth(table, 58, weights, columns);
    }

    /** The same with the width kept free given: 18 (a scroll bar) for a table without SL. */
    public static void shareWidth(TableView<?> table, int reserve, double[] weights, TableColumn<?, ?>... columns) {
        double total = 0;
        for (int i = 0; i < columns.length; i++) if (columns[i] != null) total += weights[i];
        for (int i = 0; i < columns.length; i++) {
            if (columns[i] != null) {
                double share = weights[i] / total;
                columns[i].prefWidthProperty().bind(Bindings.createDoubleBinding(
                        () -> Math.max(40, Math.floor((table.getWidth() - reserve) * share / 4) * 4), table.widthProperty()));
            }
        }
    }

    /** Puts a small title above a control of the filter row; the control keeps its place and stretch. */
    public static void filterTitle(HBox row, Region control, String title) {
        int at = row.getChildren().indexOf(control);
        if (at < 0) return;
        row.getChildren().remove(control);
        Label label = new Label(title);
        label.getStyleClass().add("filter-title");
        VBox box = new VBox(4, label, control);
        HBox.setHgrow(box, Priority.ALWAYS);
        row.getChildren().add(at, box);
    }

    /** The number of rows before the page on screen. */
    public static int pageStart(int page, ComboBox<Integer> sizeBox) {
        return page * (sizeBox != null && sizeBox.getValue() != null ? sizeBox.getValue() : TablePager.DEFAULT_PAGE_SIZE);
    }
}
