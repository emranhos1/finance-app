package com.finance.controller;

import com.finance.util.TablePager;
import com.finance.context.SessionContext;
import com.finance.entity.Account;
import com.finance.entity.Transaction;
import com.finance.entity.TransferType;
import com.finance.service.AccountService;
import com.finance.service.TransactionService;
import com.finance.service.TransferTypeService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.HBox;
import javafx.util.StringConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Controller
@RequiredArgsConstructor
public class TransferController {
    private final SessionContext sessionContext;
    private final TransactionService transactionService;
    private final AccountService accountService;
    private final TransferTypeService transferTypeService;

    @FXML private DatePicker datePicker;
    @FXML private ComboBox<Account> fromAccountComboBox;
    @FXML private ComboBox<Account> toAccountComboBox;
    @FXML private Label fromBalanceLabel;
    @FXML private Label toBalanceLabel;
    @FXML private ComboBox<TransferType> transferTypeComboBox;
    @FXML private TextField amountField;
    @FXML private TextArea noteArea;
    @FXML private Button saveTransferBtn;
    @FXML private HBox txEditButtons;

    @FXML private ComboBox<TransferType> transferTypeFilterComboBox;
    @FXML private ComboBox<Account> accountFilterComboBox;
    @FXML private DateRangeField dateFilter;

    @FXML private TableView<Transaction> transfersTable;
    @FXML private TableColumn<Transaction, LocalDate> dateColumn;
    @FXML private TableColumn<Transaction, String> typeColumn;
    @FXML private TableColumn<Transaction, String> fromColumn;
    @FXML private TableColumn<Transaction, String> toColumn;
    @FXML private TableColumn<Transaction, String> transferTypeColumn;
    @FXML private TableColumn<Transaction, BigDecimal> amountColumn;
    @FXML private TableColumn<Transaction, String> noteColumn;
    @FXML private Button trPrevPageBtn;
    @FXML private Button trNextPageBtn;
    @FXML private Label trPageLabel;
    @FXML private ComboBox<Integer> trPageSizeComboBox;

    private static final TransferType ALL_TRANSFER_TYPES_OPTION = TransferType.builder().id(null).name("All Transfer Types").build();
    private static final Account ALL_ACCOUNTS_OPTION = Account.builder().id(null).name("All Accounts").build();
    private int trCurrentPage = 0;
    private int trTotalPages = 1;

    @FXML private TableView<TransferType> typesTable;
    @FXML private TableColumn<TransferType, Long> typeIdColumn;
    @FXML private TableColumn<TransferType, String> typeNameColumn;
    @FXML private TextField typeNameField;
    @FXML private Button typeAddBtn;
    @FXML private HBox typeEditButtons;
    @FXML private ComboBox<Integer> typesPageSizeComboBox;
    @FXML private Label typesPageLabel;
    @FXML private Button typesPrevPageBtn;
    @FXML private Button typesNextPageBtn;
    private com.finance.util.TablePager<TransferType> typesPager;

    // optional display-only labels (Gold footer lines, Bento tile): a layout may leave any of them out
    @FXML private Label transferPageTotalLabel;
    @FXML private Label transferTypesCountLabel;

    private Transaction selectedTransfer = null;

    /** Transfer.fxml's root; a layout may leave it out. */
    @FXML private javafx.scene.layout.VBox transferTabRoot;

    /** N18: "+" beside the Transfer Type list, and "Back to Transfer" under the type form, jump between the two tabs. */
    private void addTabShortcuts() {
        if (transferTabRoot == null) return;
        TabPane tabs = null;
        for (javafx.scene.Node child : transferTabRoot.getChildren()) {
            if (child instanceof TabPane) tabs = (TabPane) child;
        }
        if (tabs == null) return;
        TabPane inner = tabs;

        javafx.scene.layout.VBox form = (javafx.scene.layout.VBox) transferTypeComboBox.getParent();
        int at = form.getChildren().indexOf(transferTypeComboBox);
        Button plus = new Button("+");
        plus.getStyleClass().addAll("btn-secondary", "cat-plus");
        plus.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        plus.minHeightProperty().bind(transferTypeComboBox.heightProperty());
        plus.prefHeightProperty().bind(transferTypeComboBox.heightProperty());
        plus.setTooltip(new Tooltip("Add a transfer type"));
        plus.setOnAction(e -> inner.getSelectionModel().select(1));
        form.getChildren().remove(transferTypeComboBox);
        HBox.setHgrow(transferTypeComboBox, javafx.scene.layout.Priority.ALWAYS);
        form.getChildren().add(at, new HBox(6, transferTypeComboBox, plus));

        Button back = new Button("Back to Transfer");
        back.getStyleClass().add("btn-secondary");
        back.setMaxWidth(Double.MAX_VALUE);
        back.setOnAction(e -> inner.getSelectionModel().select(0));
        ((javafx.scene.layout.VBox) typeNameField.getParent()).getChildren().add(back);
    }

    /** Mac theme only (4.4): the same page design as Transaction. */
    private void applyMacLook() {
        if (!com.finance.util.MacPage.active() || transferTabRoot == null) return;
        transferTabRoot.getStyleClass().add("mac-page");
        transferTabRoot.setStyle("-fx-padding: 0;");
        for (javafx.scene.Node child : transferTabRoot.getChildren()) {
            if (!(child instanceof TabPane)) continue;
            for (Tab tab : ((TabPane) child).getTabs()) {
                if (tab.getContent() instanceof ScrollPane) {
                    ((ScrollPane) tab.getContent()).getContent().setStyle("-fx-padding: 0 3 0 0;");
                }
            }
        }
        com.finance.util.MacPage.lowerButtons(saveTransferBtn, txEditButtons, typeAddBtn, typeEditButtons);

        // Transfer: titles over the filters, then filters + table + paging in one card
        HBox filterRow = (HBox) transferTypeFilterComboBox.getParent();
        javafx.scene.layout.VBox filters = (javafx.scene.layout.VBox) filterRow.getParent();
        com.finance.util.MacPage.filterTitle(filterRow, transferTypeFilterComboBox, "Transfer Type");
        com.finance.util.MacPage.filterTitle(filterRow, dateFilter, "Date");
        com.finance.util.MacPage.filterTitle(filterRow, accountFilterComboBox, "Account");
        filterRow.setAlignment(javafx.geometry.Pos.BOTTOM_LEFT);
        filters.getStyleClass().remove("form-pane");
        filters.getStyleClass().add("tx-filters");
        noteColumn.setMinWidth(40);
        typeColumn.setVisible(false); // every row here is a transfer (owner)
        dateColumn.setMinWidth(100); // the whole dd-MM-yyyy
        com.finance.util.MacPage.shareWidth(transfersTable, 18, new double[]{1.1, 1.4, 1.4, 1.1, 1, 1.4},
                dateColumn, fromColumn, toColumn, transferTypeColumn, amountColumn, noteColumn);
        com.finance.util.MacPage.endFormAt(datePicker, (javafx.scene.layout.VBox) transfersTable.getParent());
        com.finance.util.MacPage.card(transfersTable, filters);
        com.finance.util.RowDetails.install(transfersTable, 0, t -> true);

        // Transfer Types
        com.finance.util.MacPage.serial(typeIdColumn, () -> typesTable.getItems().stream()
                .mapToInt(t -> typesPager.getAll().indexOf(t)).min().orElse(0));
        com.finance.util.MacPage.name(typeNameColumn);
        com.finance.util.MacPage.shareWidth(typesTable, new double[]{1}, typeNameColumn);
        com.finance.util.RowDetails.install(typesTable);
        com.finance.util.MacPage.endFormAt(typeNameField, (javafx.scene.layout.VBox) typesTable.getParent());
        com.finance.util.MacPage.card(typesTable);
    }

    @FXML
    public void initialize() {
        com.finance.util.AmountInput.limit(amountField);
        setupAccountComboBoxes();
        setupTable();
        setupTypesTable();
        setupSummaries();
        applyMacLook();
        addTabShortcuts();
        loadAccounts();
        loadTypes();
        TablePager.setupSizeBox(trPageSizeComboBox, 15);
        trPageSizeComboBox.setOnAction(e -> loadTransfersPage(0));
        loadTransfersPage(0);
        datePicker.setValue(LocalDate.now());
        resetForm();
        resetTypeForm();
    }

    /** Total of the transfers on the shown page and the number of transfer types; no new query. */
    private void setupSummaries() {
        com.finance.util.UiFormat.watchItems(transfersTable, () -> {
            BigDecimal sum = BigDecimal.ZERO;
            if (transfersTable.getItems() != null) {
                for (Transaction t : transfersTable.getItems()) if (t.getAmount() != null) sum = sum.add(t.getAmount());
            }
            com.finance.util.UiFormat.setText(transferPageTotalLabel, com.finance.util.UiFormat.money(sum));
        });
        com.finance.util.UiFormat.watchItems(typesTable, () ->
                com.finance.util.UiFormat.setText(transferTypesCountLabel,
                        String.valueOf(typesPager == null ? 0 : typesPager.getAll().size())));
    }

    private void showBalance(Label label, Account account) {
        label.setText(account == null ? "" : "Available balance: ৳ " + account.getBalance().toPlainString());
    }

    private void setupAccountComboBoxes() {
        StringConverter<Account> converter = new StringConverter<Account>() {
            public String toString(Account a) {
                return a == null ? "" : a.getName() + " [" + a.getAccountType().getName() + "]";
            }
            public Account fromString(String s) { return null; }
        };
        fromAccountComboBox.setConverter(converter);
        toAccountComboBox.setConverter(converter);
        fromAccountComboBox.valueProperty().addListener((obs, o, selected) -> showBalance(fromBalanceLabel, selected));
        toAccountComboBox.valueProperty().addListener((obs, o, selected) -> showBalance(toBalanceLabel, selected));

        transferTypeComboBox.setConverter(new StringConverter<TransferType>() {
            public String toString(TransferType t) { return t == null ? "" : t.getName(); }
            public TransferType fromString(String s) { return null; }
        });

        transferTypeFilterComboBox.setConverter(new StringConverter<TransferType>() {
            public String toString(TransferType t) { return t == null ? "" : t.getName(); }
            public TransferType fromString(String s) { return null; }
        });
        transferTypeFilterComboBox.setOnAction(e -> loadTransfersPage(0));

        accountFilterComboBox.setConverter(new StringConverter<Account>() {
            public String toString(Account a) {
                if (a == null) return "";
                return a.getAccountType() == null ? a.getName() : a.getName() + " [" + a.getAccountType().getName() + "]";
            }
            public Account fromString(String s) { return null; }
        });
        accountFilterComboBox.setOnAction(e -> loadTransfersPage(0));

        dateFilter.setOnChange(() -> loadTransfersPage(0));
    }

    private void setupTable() {
        dateColumn.setCellValueFactory(new PropertyValueFactory<>("date"));
        com.finance.util.UiFormat.dateColumn(dateColumn);
        amountColumn.setCellValueFactory(new PropertyValueFactory<>("amount"));
        noteColumn.setCellValueFactory(new PropertyValueFactory<>("note"));

        typeColumn.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getType().name()));
        com.finance.util.UiFormat.chipColumn(typeColumn, com.finance.util.UiFormat::transferTypeLabel, com.finance.util.UiFormat::typeChipClass);
        com.finance.util.UiFormat.amountColumn(amountColumn);

        fromColumn.setCellValueFactory(cd -> {
            Long accId = cd.getValue().getFromAccountId();
            if (accId == null) return new SimpleStringProperty("-");
            try { return new SimpleStringProperty(accountService.getAccountById(accId).getName()); }
            catch (Exception e) { return new SimpleStringProperty("-"); }
        });

        toColumn.setCellValueFactory(cd -> {
            Long accId = cd.getValue().getToAccountId();
            if (accId == null) return new SimpleStringProperty("-");
            try { return new SimpleStringProperty(accountService.getAccountById(accId).getName()); }
            catch (Exception e) { return new SimpleStringProperty("-"); }
        });

        transferTypeColumn.setCellValueFactory(cd -> {
            Long typeId = cd.getValue().getTransferTypeId();
            if (typeId == null) return new SimpleStringProperty("-");
            try { return new SimpleStringProperty(transferTypeService.getTransferTypeById(typeId).getName()); }
            catch (Exception e) { return new SimpleStringProperty("-"); }
        });

        transfersTable.getSelectionModel().selectedItemProperty().addListener((obs, o, sel) -> {
            if (sel != null) populateFormForEdit(sel);
        });
    }

    private void populateFormForEdit(Transaction tx) {
        selectedTransfer = tx;
        datePicker.setValue(tx.getDate());
        amountField.setText(tx.getAmount().toPlainString());
        noteArea.setText(tx.getNote() != null ? tx.getNote() : "");

        if (tx.getFromAccountId() != null) fromAccountComboBox.getItems().stream()
                .filter(a -> a.getId().equals(tx.getFromAccountId())).findFirst().ifPresent(fromAccountComboBox::setValue);
        if (tx.getToAccountId() != null) toAccountComboBox.getItems().stream()
                .filter(a -> a.getId().equals(tx.getToAccountId())).findFirst().ifPresent(toAccountComboBox::setValue);
        if (tx.getTransferTypeId() != null) transferTypeComboBox.getItems().stream()
                .filter(t -> t.getId().equals(tx.getTransferTypeId())).findFirst().ifPresent(transferTypeComboBox::setValue);
        else transferTypeComboBox.setValue(null);

        // update only changes date, amount, transfer type and note, so the accounts are locked while editing
        fromAccountComboBox.setDisable(true);
        toAccountComboBox.setDisable(true);

        saveTransferBtn.setVisible(false);
        saveTransferBtn.setManaged(false);
        txEditButtons.setVisible(true);
        txEditButtons.setManaged(true);
    }

    private void loadAccounts() {
        List<Account> accounts = accountService.getAccountsByUserId(sessionContext.getCurrentUserId());
        List<Account> openAccounts = accountService.getOpenAccountsByUserId(sessionContext.getCurrentUserId());
        fromAccountComboBox.setItems(FXCollections.observableArrayList(openAccounts));
        toAccountComboBox.setItems(FXCollections.observableArrayList(openAccounts));

        Account currentFilter = accountFilterComboBox.getValue();
        List<Account> filterOptions = new ArrayList<>();
        filterOptions.add(ALL_ACCOUNTS_OPTION);
        filterOptions.addAll(accounts);
        accountFilterComboBox.setItems(FXCollections.observableArrayList(filterOptions));
        accountFilterComboBox.setValue(currentFilter != null ? currentFilter : ALL_ACCOUNTS_OPTION);
    }

    private void loadTransfersPage(int page) {
        int pageSize = trPageSizeComboBox.getValue() != null ? trPageSizeComboBox.getValue() : 15;
        Pageable pageable = PageRequest.of(page, pageSize);

        TransferType selectedType = transferTypeFilterComboBox.getValue();
        Long transferTypeId = (selectedType != null && selectedType.getId() != null) ? selectedType.getId() : null;
        Account selectedAccount = accountFilterComboBox.getValue();
        Long accountId = (selectedAccount != null && selectedAccount.getId() != null) ? selectedAccount.getId() : null;
        LocalDate startDate = dateFilter.getStart();
        LocalDate endDate = dateFilter.getEnd();

        Page<Transaction> result = transactionService.getTransfersPage(sessionContext.getCurrentUserId(),
                transferTypeId, startDate, endDate, accountId, pageable);

        trCurrentPage = result.getNumber();
        trTotalPages = Math.max(result.getTotalPages(), 1);
        transfersTable.setItems(FXCollections.observableArrayList(result.getContent()));
        trPageLabel.setText("Page " + (trCurrentPage + 1) + " of " + trTotalPages + " (" + result.getTotalElements() + " total)");
        trPrevPageBtn.setDisable(trCurrentPage <= 0);
        trNextPageBtn.setDisable(trCurrentPage >= trTotalPages - 1);
    }

    @FXML
    public void handleTrPrevPage() {
        if (trCurrentPage > 0) loadTransfersPage(trCurrentPage - 1);
    }

    @FXML
    public void handleTrNextPage() {
        if (trCurrentPage < trTotalPages - 1) loadTransfersPage(trCurrentPage + 1);
    }

    @FXML
    public void handleSaveTransfer() {
        Account from = fromAccountComboBox.getValue();
        Account to = toAccountComboBox.getValue();
        TransferType transferType = transferTypeComboBox.getValue();
        LocalDate date = com.finance.util.DatePickerUtil.readDate(datePicker);
        String amountStr = amountField.getText().trim();
        String note = noteArea.getText().trim();
        if (from == null || to == null || amountStr.isEmpty() || transferType == null || date == null) {
            showAlert("Validation Error", "From Account, To Account, Transfer Type, Date and Amount are required"); return;
        }
        if (from.getId().equals(to.getId())) {
            showAlert("Validation Error", "Source and destination accounts must be different"); return;
        }
        if (!confirm("Save this transfer?")) return;
        try {
            transactionService.recordTransferTransaction(
                    sessionContext.getCurrentUserId(), date, new BigDecimal(amountStr), from.getId(), to.getId(),
                    transferType.getId(), note);
            resetForm(); loadAccounts(); loadTransfersPage(0);
        } catch (NumberFormatException e) {
            showAlert("Validation Error", "Amount must be a valid number");
        } catch (Exception e) { showAlert("Error", e.getMessage()); }
    }

    @FXML
    public void handleUpdateTransfer() {
        if (selectedTransfer == null) return;
        LocalDate date = com.finance.util.DatePickerUtil.readDate(datePicker);
        String amountStr = amountField.getText().trim();
        String note = noteArea.getText().trim();
        TransferType transferType = transferTypeComboBox.getValue();
        if (amountStr.isEmpty() || transferType == null || date == null) {
            showAlert("Validation Error", "Amount, Transfer Type and Date are required"); return;
        }
        if (!confirm("Update this transfer?")) return;
        try {
            transactionService.updateTransaction(selectedTransfer.getId(), sessionContext.getCurrentUserId(),
                    date, new BigDecimal(amountStr), null, transferType.getId(), note);
            resetForm(); loadAccounts(); loadTransfersPage(0);
        } catch (NumberFormatException e) {
            showAlert("Validation Error", "Amount must be a valid number");
        } catch (Exception e) { showAlert("Error", e.getMessage()); }
    }

    @FXML
    public void handleDeleteTransfer() {
        if (selectedTransfer == null) return;
        if (!confirm("Delete this transfer? The account balances will be reversed.")) return;
        try {
            transactionService.deleteTransaction(selectedTransfer.getId(), sessionContext.getCurrentUserId());
            resetForm(); loadAccounts(); loadTransfersPage(0);
        } catch (Exception e) { showAlert("Error", e.getMessage()); }
    }

    @FXML
    public void handleCancelTransfer() { resetForm(); }

    private void resetForm() {
        selectedTransfer = null;
        fromAccountComboBox.setDisable(false);
        toAccountComboBox.setDisable(false);
        datePicker.setValue(LocalDate.now());
        fromAccountComboBox.setValue(null);
        toAccountComboBox.setValue(null);
        transferTypeComboBox.setValue(null);
        amountField.clear();
        noteArea.clear();
        transfersTable.getSelectionModel().clearSelection();
        saveTransferBtn.setVisible(true);
        saveTransferBtn.setManaged(true);
        txEditButtons.setVisible(false);
        txEditButtons.setManaged(false);
    }

    private void setupTypesTable() {
        typesPager = new com.finance.util.TablePager<>(typesTable, typesPageSizeComboBox, typesPageLabel,
                typesPrevPageBtn, typesNextPageBtn);
        typesPageSizeComboBox.setValue(15);
        // SL: position in the whole list, so it continues across pages; not the database id
        typeIdColumn.setCellValueFactory(cd ->
                new javafx.beans.property.SimpleObjectProperty<>(typesPager.getAll().indexOf(cd.getValue()) + 1L));
        typeNameColumn.setCellValueFactory(new PropertyValueFactory<>("name"));
        typesTable.getSelectionModel().selectedItemProperty().addListener((obs, o, sel) -> {
            if (sel != null) {
                typeNameField.setText(sel.getName());
                typeAddBtn.setVisible(false); typeAddBtn.setManaged(false);
                typeEditButtons.setVisible(true); typeEditButtons.setManaged(true);
            }
        });
    }

    private void loadTypes() {
        List<TransferType> types = transferTypeService.getTransferTypesByUserId(sessionContext.getCurrentUserId());
        transferTypeComboBox.setItems(FXCollections.observableArrayList(types));
        typesPager.setAll(types);

        TransferType currentFilter = transferTypeFilterComboBox.getValue();
        List<TransferType> filterOptions = new ArrayList<>();
        filterOptions.add(ALL_TRANSFER_TYPES_OPTION);
        filterOptions.addAll(types);
        transferTypeFilterComboBox.setItems(FXCollections.observableArrayList(filterOptions));
        transferTypeFilterComboBox.setValue(currentFilter != null ? currentFilter : ALL_TRANSFER_TYPES_OPTION);
    }

    @FXML
    public void handleClearFilters() {
        transferTypeFilterComboBox.setValue(ALL_TRANSFER_TYPES_OPTION);
        accountFilterComboBox.setValue(ALL_ACCOUNTS_OPTION);
        dateFilter.clear();
        loadTransfersPage(0);
    }

    @FXML public void handleAddType() {
        String name = typeNameField.getText().trim();
        if (name.isEmpty()) { showAlert("Validation Error", "Type name cannot be empty"); return; }
        if (!confirm("Add transfer type '" + name + "'?")) return;
        try { transferTypeService.createTransferType(sessionContext.getCurrentUserId(), name); resetTypeForm(); loadTypes();
        } catch (Exception e) { showAlert("Error", e.getMessage()); }
    }

    @FXML public void handleUpdateType() {
        TransferType sel = typesTable.getSelectionModel().getSelectedItem();
        if (sel == null) return;
        String name = typeNameField.getText().trim();
        if (name.isEmpty()) { showAlert("Validation Error", "Name cannot be empty"); return; }
        if (!confirm("Update type '" + sel.getName() + "' to '" + name + "'?")) return;
        try { transferTypeService.updateTransferType(sel.getId(), sessionContext.getCurrentUserId(), name); resetTypeForm(); loadTypes();
        } catch (Exception e) { showAlert("Error", e.getMessage()); }
    }

    @FXML public void handleDeleteType() {
        TransferType sel = typesTable.getSelectionModel().getSelectedItem();
        if (sel == null) return;
        if (!confirm("Delete type '" + sel.getName() + "'?")) return;
        try { transferTypeService.deleteTransferType(sel.getId(), sessionContext.getCurrentUserId()); resetTypeForm(); loadTypes();
        } catch (Exception e) { showAlert("Error", e.getMessage()); }
    }

    @FXML public void handleCancelType() { resetTypeForm(); }

    private void resetTypeForm() {
        typeNameField.clear();
        typesTable.getSelectionModel().clearSelection();
        typeAddBtn.setVisible(true); typeAddBtn.setManaged(true);
        typeEditButtons.setVisible(false); typeEditButtons.setManaged(false);
    }

    private boolean confirm(String msg) {
        return com.finance.util.AppDialogs.confirm(msg);
    }

    private void showAlert(String title, String msg) {
        com.finance.util.AppDialogs.info(title, msg);
    }
}
