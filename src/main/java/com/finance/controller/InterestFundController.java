package com.finance.controller;

import com.finance.context.SessionContext;
import com.finance.entity.Account;
import com.finance.entity.Category;
import com.finance.entity.Transaction;
import com.finance.service.AccountService;
import com.finance.service.CategoryService;
import com.finance.service.TransactionService;
import com.finance.util.AppAlert;
import com.finance.util.AppDialogs;
import com.finance.util.DatePickerUtil;
import com.finance.util.TablePager;
import com.finance.util.UiFormat;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.util.StringConverter;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Interest Fund tab: bank interest kept apart so it can be donated. A ledger view only: it reads the transactions
 * flagged Interest (INCOME) or Donation (EXPENSE), never changes a balance. Left to donate = interest - donated, never
 * below 0; what was given beyond the interest shows as "Extra given".
 */
@Controller
@RequiredArgsConstructor
public class InterestFundController {
    private final SessionContext sessionContext;
    private final TransactionService transactionService;
    private final AccountService accountService;
    private final CategoryService categoryService;

    @FXML private Label openingLabel;
    @FXML private Label openingDateLabel;
    @FXML private Label totalInterestLabel;
    @FXML private Label totalDonatedLabel;
    @FXML private Label remainingLabel;
    @FXML private VBox extraCard;
    @FXML private Label extraLabel;

    @FXML private TableView<Transaction> interestTable;
    @FXML private TableColumn<Transaction, String> interestDateColumn;
    @FXML private TableColumn<Transaction, String> interestAccountColumn;
    @FXML private TableColumn<Transaction, BigDecimal> interestAmountColumn;
    @FXML private TableColumn<Transaction, String> interestNoteColumn;
    @FXML private Button interestPrevPageBtn;
    @FXML private Button interestNextPageBtn;
    @FXML private Label interestPageLabel;
    @FXML private ComboBox<Integer> interestPageSizeComboBox;
    @FXML private Button removeInterestBtn;

    @FXML private TableView<Transaction> donationTable;
    @FXML private TableColumn<Transaction, String> donationDateColumn;
    @FXML private TableColumn<Transaction, String> donationAccountColumn;
    @FXML private TableColumn<Transaction, BigDecimal> donationAmountColumn;
    @FXML private TableColumn<Transaction, String> donationNoteColumn;
    @FXML private Button donationPrevPageBtn;
    @FXML private Button donationNextPageBtn;
    @FXML private Label donationPageLabel;
    @FXML private ComboBox<Integer> donationPageSizeComboBox;
    @FXML private Button removeDonationBtn;

    private TablePager<Transaction> interestPager;
    private TablePager<Transaction> donationPager;
    private Map<Long, String> accountNames = new HashMap<>();

    /** InterestFund.fxml's page box; a layout may leave it out. */
    @FXML private VBox fundPage;

    /** Mac theme only (4.7): each list is one card with its paging row and buttons, like the other pages. */
    private void applyMacLook() {
        if (!com.finance.util.MacPage.active() || fundPage == null) return;
        fundPage.getStyleClass().add("mac-page");
        fundPage.setStyle("-fx-padding: 0 3 0 0;");
        fundPage.setSpacing(8);
        ((HBox) totalInterestLabel.getParent().getParent()).setSpacing(8);
        for (TableView<Transaction> table : List.of(interestTable, donationTable)) {
            VBox card = (VBox) table.getParent();
            card.getStyleClass().remove("form-pane"); // that is the narrow form of the other pages
            card.getStyleClass().add("table-card");
            com.finance.util.RowDetails.install(table, 0, row -> true);
        }
        interestDateColumn.setMinWidth(100); // the whole dd-MM-yyyy
        donationDateColumn.setMinWidth(100);
        double[] weights = {1, 1.3, 1, 1.4};
        com.finance.util.MacPage.shareWidth(interestTable, 18, weights,
                interestDateColumn, interestAccountColumn, interestAmountColumn, interestNoteColumn);
        com.finance.util.MacPage.shareWidth(donationTable, 18, weights,
                donationDateColumn, donationAccountColumn, donationAmountColumn, donationNoteColumn);
    }

    @FXML
    public void initialize() {
        setupTable(interestDateColumn, interestAccountColumn, interestAmountColumn, interestNoteColumn, true);
        setupTable(donationDateColumn, donationAccountColumn, donationAmountColumn, donationNoteColumn, false);
        interestPager = new TablePager<>(interestTable, interestPageSizeComboBox, interestPageLabel,
                interestPrevPageBtn, interestNextPageBtn);
        donationPager = new TablePager<>(donationTable, donationPageSizeComboBox, donationPageLabel,
                donationPrevPageBtn, donationNextPageBtn);
        interestPageSizeComboBox.setValue(10);
        donationPageSizeComboBox.setValue(10);
        applyMacLook();
        removeInterestBtn.disableProperty().bind(interestTable.getSelectionModel().selectedItemProperty().isNull());
        removeDonationBtn.disableProperty().bind(donationTable.getSelectionModel().selectedItemProperty().isNull());
        load();
    }

    private void setupTable(TableColumn<Transaction, String> date, TableColumn<Transaction, String> account,
                            TableColumn<Transaction, BigDecimal> amount, TableColumn<Transaction, String> note,
                            boolean income) {
        date.setCellValueFactory(cd -> new SimpleStringProperty(com.finance.util.UiFormat.date(cd.getValue().getDate())));
        date.setComparator(com.finance.util.UiFormat.DATE_TEXT_ORDER);
        account.setCellValueFactory(cd -> {
            Long id = income ? cd.getValue().getToAccountId() : cd.getValue().getFromAccountId();
            return new SimpleStringProperty(id == null ? "" : accountNames.getOrDefault(id, ""));
        });
        amount.setCellValueFactory(cd -> new SimpleObjectProperty<>(cd.getValue().getAmount()));
        UiFormat.amountColumn(amount, (row, v) -> income ? UiFormat.Tone.POS : UiFormat.Tone.NEG);
        note.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getNote() == null ? "" : cd.getValue().getNote()));
    }

    /** Reads everything again: the totals, both tables (each keeps its page) and the account names. */
    private void load() {
        Long userId = sessionContext.getCurrentUserId();
        accountNames = new HashMap<>();
        for (Account a : accountService.getAccountsByUserId(userId)) accountNames.put(a.getId(), a.getName());

        TransactionService.InterestFundSummary s = transactionService.getInterestFundSummary(userId);
        openingLabel.setText(UiFormat.money(s.opening()));
        openingDateLabel.setText(s.openingStart() == null ? "Not set" : "Counting from " + s.openingStart());
        totalInterestLabel.setText(UiFormat.money(s.totalInterest()));
        totalDonatedLabel.setText(UiFormat.money(s.totalDonated()));
        remainingLabel.setText(UiFormat.money(s.remaining()));
        boolean extra = s.extraGiven().signum() > 0;
        extraCard.setVisible(extra);
        extraCard.setManaged(extra);
        extraLabel.setText(UiFormat.money(s.extraGiven()));

        interestPager.setAll(transactionService.getInterestTransactions(userId));
        donationPager.setAll(transactionService.getDonationTransactions(userId));
        interestTable.refresh();
        donationTable.refresh();
    }

    @FXML public void handleAddInterest() { addFromOld(Transaction.TransactionType.INCOME); }

    @FXML public void handleAddDonation() { addFromOld(Transaction.TransactionType.EXPENSE); }

    @FXML
    public void handleRemoveInterest() {
        Transaction tx = interestTable.getSelectionModel().getSelectedItem();
        if (tx == null) return;
        if (!AppDialogs.confirm("Stop counting this income as interest? The transaction itself stays.")) return;
        try {
            transactionService.setInterestFlag(tx.getId(), sessionContext.getCurrentUserId(), false);
            load();
        } catch (Exception e) { AppDialogs.info("Error", e.getMessage()); }
    }

    @FXML
    public void handleRemoveDonation() {
        Transaction tx = donationTable.getSelectionModel().getSelectedItem();
        if (tx == null) return;
        if (!AppDialogs.confirm("Stop counting this expense as a donation? The transaction itself stays.")) return;
        try {
            transactionService.setDonationFlag(tx.getId(), sessionContext.getCurrentUserId(), false);
            load();
        } catch (Exception e) { AppDialogs.info("Error", e.getMessage()); }
    }

    /** Lists the not yet counted INCOME (or EXPENSE) transactions; the ticked ones get the Interest (Donation) flag. */
    private void addFromOld(Transaction.TransactionType type) {
        boolean income = type == Transaction.TransactionType.INCOME;
        Long userId = sessionContext.getCurrentUserId();
        List<Transaction> candidates = transactionService.getUnflaggedForFund(userId, type);
        if (candidates.isEmpty()) {
            AppDialogs.info(income ? "Add interest" : "Add donations",
                    "There is no " + (income ? "income" : "expense") + " transaction left to add.");
            return;
        }

        // filters (date range empty = all dates, and category) plus paging; ticks are kept while they change
        DateRangeField dateFilter = new DateRangeField();
        dateFilter.setMinWidth(150);
        dateFilter.setMaxWidth(Double.MAX_VALUE);
        ComboBox<Category> categoryFilter = new ComboBox<>();
        categoryFilter.setMaxWidth(Double.MAX_VALUE);
        categoryFilter.setConverter(new StringConverter<Category>() {
            public String toString(Category c) { return c == null ? "" : c.getName(); }
            public Category fromString(String s) { return null; }
        });
        Category allCategories = Category.builder().id(null).name("All Categories").build();
        List<Category> catOptions = new ArrayList<>();
        catOptions.add(allCategories);
        catOptions.addAll(income ? categoryService.getIncomeCategories(userId) : categoryService.getExpenseCategories(userId));
        categoryFilter.setItems(FXCollections.observableArrayList(catOptions));
        categoryFilter.setValue(allCategories);
        Button clearBtn = new Button("Clear");
        clearBtn.getStyleClass().addAll("btn-secondary", "btn-reset");
        HBox.setHgrow(dateFilter, Priority.ALWAYS);
        HBox.setHgrow(categoryFilter, Priority.ALWAYS);
        HBox filterRow = new HBox(8, dateFilter, categoryFilter, clearBtn);

        // paging: ticks are kept while the page changes
        VBox list = new VBox(8);
        Set<Transaction> ticked = new LinkedHashSet<>();
        int[] page = {0};
        Button prevBtn = new Button("◀ Prev");
        prevBtn.getStyleClass().addAll("btn-secondary", "btn-pager");
        Button nextBtn = new Button("Next ▶");
        nextBtn.getStyleClass().addAll("btn-secondary", "btn-pager");
        Label pageLabel = new Label();
        ComboBox<Integer> sizeBox = new ComboBox<>();
        com.finance.util.TablePager.setupSizeBox(sizeBox, 10);
        Runnable fill = () -> {
            LocalDate from = dateFilter.getStart();
            LocalDate to = dateFilter.getEnd();
            Long catId = categoryFilter.getValue() == null ? null : categoryFilter.getValue().getId();
            List<Transaction> shown = new ArrayList<>();
            for (Transaction t : candidates) {
                if (from != null && (t.getDate().isBefore(from) || t.getDate().isAfter(to))) continue;
                if (catId != null && !catId.equals(t.getCategoryId())) continue;
                shown.add(t);
            }
            int size = sizeBox.getValue();
            int pages = Math.max(1, (shown.size() + size - 1) / size);
            page[0] = Math.min(Math.max(page[0], 0), pages - 1);
            list.getChildren().clear();
            for (Transaction t : shown.subList(page[0] * size, Math.min(shown.size(), (page[0] + 1) * size))) {
                String note = t.getNote() == null || t.getNote().isBlank() ? "" : "  -  " + t.getNote();
                Long accId = income ? t.getToAccountId() : t.getFromAccountId();
                CheckBox box = new CheckBox(com.finance.util.UiFormat.date(t.getDate()) + "  " + accountNames.getOrDefault(accId, "") + "  "
                        + UiFormat.money(t.getAmount()) + note);
                box.setSelected(ticked.contains(t));
                box.selectedProperty().addListener((o, was, now) -> { if (now) ticked.add(t); else ticked.remove(t); });
                list.getChildren().add(box);
            }
            pageLabel.setText("Page " + (page[0] + 1) + " of " + pages + " (" + shown.size() + " total)");
            prevBtn.setDisable(page[0] == 0);
            nextBtn.setDisable(page[0] >= pages - 1);
        };
        prevBtn.setOnAction(e -> { page[0]--; fill.run(); });
        nextBtn.setOnAction(e -> { page[0]++; fill.run(); });
        sizeBox.setOnAction(e -> { page[0] = 0; fill.run(); });
        dateFilter.setOnChange(() -> { page[0] = 0; fill.run(); });
        categoryFilter.setOnAction(e -> { page[0] = 0; fill.run(); });
        clearBtn.setOnAction(e -> { dateFilter.clear(); categoryFilter.setValue(allCategories); page[0] = 0; fill.run(); });
        fill.run();
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox pagerRow = new HBox(8, prevBtn, pageLabel, nextBtn, spacer, new Label("Rows per page:"), sizeBox);
        pagerRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(520);
        scroll.setPrefViewportHeight(340);

        if (!showOkCancel(income ? "Add interest from old transactions" : "Add donations from old transactions",
                new Label(income ? "Tick the incomes that are bank interest:" : "Tick the expenses that are donations:"),
                filterRow, scroll, pagerRow)) return;
        try {
            for (Transaction t : ticked) {
                if (income) transactionService.setInterestFlag(t.getId(), userId, true);
                else transactionService.setDonationFlag(t.getId(), userId, true);
            }
        } catch (Exception e) { AppDialogs.info("Error", e.getMessage()); }
        load();
    }

    /** Opening balance, like the initial balance of an account: what was left to donate before the start date. */
    @FXML
    public void handleSetOpening() {
        Long userId = sessionContext.getCurrentUserId();
        var current = transactionService.getInterestFundOpening(userId);
        TextField amountField = new TextField(current.map(o -> o.getAmount().toPlainString()).orElse(""));
        amountField.setPromptText("0.00");
        com.finance.util.AmountInput.limit(amountField);
        DatePicker datePicker = new DatePicker(current.map(o -> o.getStartDate()).orElse(LocalDate.now()));
        datePicker.setMaxWidth(Double.MAX_VALUE);
        Label hint = new Label("The fund counts only the transactions from this date on. Older ones are hidden.");
        hint.getStyleClass().add("hint-label");
        hint.setWrapText(true);
        if (!showOkCancel("Opening balance", new Label("Left to donate before the start date (write minus if more was given than the interest)"), amountField,
                new Label("Counting starts from"), datePicker, hint)) return;
        try {
            BigDecimal amount = new BigDecimal(amountField.getText().trim().replace(",", ""));
            LocalDate start = DatePickerUtil.readDate(datePicker);
            transactionService.setInterestFundOpening(userId, amount, start);
        } catch (NumberFormatException e) {
            AppDialogs.info("Error", "Enter the amount as a number, for example 3430.64");
            return;
        } catch (Exception e) {
            AppDialogs.info("Error", e.getMessage());
            return;
        }
        load();
    }

    /** A dialog with the given content and its own equal-width OK / Cancel row (same as the Total dialog). True on OK. */
    private boolean showOkCancel(String title, javafx.scene.Node... content) {
        Alert dialog = new AppAlert(Alert.AlertType.CONFIRMATION);
        dialog.setTitle(title);
        dialog.setHeaderText(null);
        dialog.setGraphic(null);
        Button okBtn = new Button("OK");
        okBtn.getStyleClass().add("btn-primary");
        okBtn.setDefaultButton(true);
        okBtn.setOnAction(e -> dialog.setResult(ButtonType.OK));
        Button cancelBtn = new Button("Cancel");
        cancelBtn.getStyleClass().addAll("btn-secondary", "btn-reset");
        cancelBtn.setCancelButton(true);
        cancelBtn.setOnAction(e -> dialog.setResult(ButtonType.CANCEL));
        for (Button b : new Button[]{okBtn, cancelBtn}) {
            b.setPrefWidth(150);
            b.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(b, Priority.ALWAYS);
        }
        // a hidden Cancel keeps the window's X button working (a dialog with no button types cannot be closed by X)
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.CANCEL);
        javafx.scene.Node hiddenCancel = dialog.getDialogPane().lookupButton(ButtonType.CANCEL);
        hiddenCancel.setVisible(false);
        hiddenCancel.setManaged(false);
        javafx.scene.Node standardBar = dialog.getDialogPane().lookup(".button-bar");
        if (standardBar != null) { standardBar.setVisible(false); standardBar.setManaged(false); }
        VBox box = new VBox(10);
        box.getChildren().addAll(content);
        box.getChildren().add(new HBox(10, okBtn, cancelBtn));
        dialog.getDialogPane().setContent(box);
        return dialog.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }
}
