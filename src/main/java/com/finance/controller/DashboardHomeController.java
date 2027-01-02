package com.finance.controller;

import com.finance.context.SessionContext;
import com.finance.entity.Account;
import com.finance.entity.AccountType;
import com.finance.entity.Category;
import com.finance.entity.Loan;
import com.finance.entity.MonthlyExpenseOverride;
import com.finance.entity.Transaction;
import com.finance.service.AccountService;
import com.finance.service.AccountTypeService;
import com.finance.service.CategoryService;
import com.finance.service.LoanService;
import com.finance.service.MonthlyExpenseOverrideService;
import com.finance.service.TransactionService;
import javafx.animation.PauseTransition;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.chart.PieChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.StrokeLineCap;
import javafx.util.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class DashboardHomeController {
    private final SessionContext sessionContext;
    private final AccountService accountService;
    private final AccountTypeService accountTypeService;
    private final TransactionService transactionService;
    private final CategoryService categoryService;
    private final MonthlyExpenseOverrideService monthlyExpenseOverrideService;
    private final LoanService loanService;
    private final DashboardController dashboardController;

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH);
    private static final DateTimeFormatter FULL_MONTH_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    // fixed month column, value columns share the rest
    private static final int CARDS_PER_ROW = 4;
    /** Column widths (percent) of the 4 cards of a row; must match the ColumnConstraints of the summary cards in DashboardHome.fxml. */
    private static final double[] CARD_COLUMN_PERCENT = {22.67, 22.66, 22.67, 32};
    private static final double MONTH_COL_WIDTH = 50;
    private static final double VALUE_COL_WIDTH = 120;
    private static final String[] BADGE_PALETTE = {"badge-teal", "badge-gold", "badge-blue", "badge-purple", "badge-rose", "badge-mint"};

    @FXML private HBox loanReminderBanner;
    @FXML private Label loanReminderLabel;

    @FXML private HBox maturityReminderBanner;
    @FXML private Label maturityReminderLabel;

    @FXML private HBox lowBalanceReminderBanner;
    @FXML private Label lowBalanceReminderLabel;

    @FXML private VBox balanceCardsBox;


    @FXML private VBox recentTxBox;

    @FXML private StackPane expenseRingStack;
    @FXML private Label expenseRingLabel;
    @FXML private Label topExpenseLabel;
    @FXML private Label topExpenseNameLabel;
    @FXML private Label topExpenseAmountLabel;
    @FXML private PieChart dashExpensePieChart;
    @FXML private VBox dashPieLegend; // optional: the category names at the left of the pie

    @FXML private VBox loansCard;
    @FXML private VBox loansBox;
    @FXML private HBox loansTotalBox;
    @FXML private VBox donateBox; // optional: "Left to donate" at the bottom of the loans card

    @FXML private VBox monthlyIncomeExpenseBox;
    @FXML private ComboBox<Integer> monthlyYearCombo;

    private int selectedYear;
    /** True while the year list is refilled, so it is not a user pick. */
    private boolean updatingYearCombo;

    @FXML
    public void initialize() {
        // the banners are bold and name accounts / people, which can be Bangla (bold Bangla would show as boxes)
        com.finance.util.BanglaFont.apply(loanReminderLabel);
        com.finance.util.BanglaFont.apply(maturityReminderLabel);
        com.finance.util.BanglaFont.apply(lowBalanceReminderLabel);
        // Mac design: a "Year" caption before the year box
        if (macLayout() && monthlyYearCombo.getParent() instanceof HBox) {
            HBox header = (HBox) monthlyYearCombo.getParent();
            header.getChildren().add(header.getChildren().indexOf(monthlyYearCombo), styledLabel("Year", "dash-year-label"));
        }
        selectedYear = LocalDate.now().getYear();
        monthlyYearCombo.setOnAction(e -> {
            if (updatingYearCombo || monthlyYearCombo.getValue() == null) return;
            selectedYear = monthlyYearCombo.getValue();
            refreshDashboard();
        });
        refreshDashboard();
        showLoanReminderToast();
        loanReminderBanner.setCursor(javafx.scene.Cursor.HAND);
        loanReminderBanner.setOnMouseClicked(e -> dashboardController.goToLoansTab());

        showMaturityReminderToast();
        maturityReminderBanner.setCursor(javafx.scene.Cursor.HAND);
        maturityReminderBanner.setOnMouseClicked(e -> dashboardController.goToAccountsTab());

        showLowBalanceToast();
        lowBalanceReminderBanner.setCursor(javafx.scene.Cursor.HAND);
        lowBalanceReminderBanner.setOnMouseClicked(e -> dashboardController.goToAccountsTab());

        loansCard.setCursor(javafx.scene.Cursor.HAND);
        loansCard.setOnMouseClicked(e -> dashboardController.goToLoansTab());
    }

    private void showLoanReminderToast() {
        List<Loan> dueLoans = loanService.getDueSoonOrOverdueLoans(sessionContext.getCurrentUserId(), 3);
        if (dueLoans.isEmpty()) {
            loanReminderBanner.setVisible(false);
            loanReminderBanner.setManaged(false);
            return;
        }

        LocalDate today = LocalDate.now();
        Loan first = dueLoans.get(0);
        long daysDiff = ChronoUnit.DAYS.between(today, first.getDueDate());
        String status = daysDiff < 0 ? "overdue by " + (-daysDiff) + " day(s)"
                : daysDiff == 0 ? "due today"
                : "due in " + daysDiff + " day(s)";
        String message = dueLoans.size() == 1
                ? "Loan with " + first.getPersonName() + " is " + status + " — check the Loans tab."
                : dueLoans.size() + " loans are due soon or overdue — check the Loans tab.";
        loanReminderLabel.setText(message);
        loanReminderBanner.setVisible(true);
        loanReminderBanner.setManaged(true);

        PauseTransition pause = new PauseTransition(Duration.seconds(6));
        pause.setOnFinished(e -> {
            loanReminderBanner.setVisible(false);
            loanReminderBanner.setManaged(false);
        });
        pause.play();
    }

    private void showMaturityReminderToast() {
        List<Account> maturingAccounts = accountService.getUpcomingMaturities(sessionContext.getCurrentUserId(), 3);
        if (maturingAccounts.isEmpty()) {
            maturityReminderBanner.setVisible(false);
            maturityReminderBanner.setManaged(false);
            return;
        }

        LocalDate today = LocalDate.now();
        Account first = maturingAccounts.get(0);
        long daysDiff = ChronoUnit.DAYS.between(today, first.getMaturityDate());
        String status = daysDiff < 0 ? "matured " + (-daysDiff) + " day(s) ago"
                : daysDiff == 0 ? "matures today"
                : "matures in " + daysDiff + " day(s)";
        String message = maturingAccounts.size() == 1
                ? first.getName() + " " + status + " — check the Accounts tab."
                : maturingAccounts.size() + " accounts are maturing soon or overdue — check the Accounts tab.";
        maturityReminderLabel.setText(message);
        maturityReminderBanner.setVisible(true);
        maturityReminderBanner.setManaged(true);

        PauseTransition pause = new PauseTransition(Duration.seconds(6));
        pause.setOnFinished(e -> {
            maturityReminderBanner.setVisible(false);
            maturityReminderBanner.setManaged(false);
        });
        pause.play();
    }

    private void showLowBalanceToast() {
        List<Account> lowAccounts = accountService.getAccountsBelowThreshold(sessionContext.getCurrentUserId());
        if (lowAccounts.isEmpty()) {
            lowBalanceReminderBanner.setVisible(false);
            lowBalanceReminderBanner.setManaged(false);
            return;
        }

        Account first = lowAccounts.get(0);
        String message = lowAccounts.size() == 1
                ? first.getName() + " balance is low: ৳ " + com.finance.util.UiFormat.number(first.getBalance())
                        + " (alert limit ৳ " + com.finance.util.UiFormat.number(first.getLowBalanceThreshold()) + ")."
                : lowAccounts.size() + " accounts are below their low-balance alert: "
                        + lowAccounts.stream().map(Account::getName).collect(java.util.stream.Collectors.joining(", "));
        lowBalanceReminderLabel.setText(message);
        lowBalanceReminderBanner.setVisible(true);
        lowBalanceReminderBanner.setManaged(true);

        PauseTransition pause = new PauseTransition(Duration.seconds(6));
        pause.setOnFinished(e -> {
            lowBalanceReminderBanner.setVisible(false);
            lowBalanceReminderBanner.setManaged(false);
        });
        pause.play();
    }

    public void refreshDashboard() {
        Long userId = sessionContext.getCurrentUserId();
        LocalDate today = LocalDate.now();
        LocalDate monthStart = today.withDayOfMonth(1);

        List<Account> accounts = accountService.getAccountsByUserId(userId);

        buildBalanceCards(userId);
        buildLoans(userId);
        buildRecentTransactions(userId, accounts);
        buildExpenseRing(userId, accounts, monthStart, today);
        buildTopExpense(userId, accounts, monthStart, today);
        refreshYearCombo(userId);
        MonthlyFigures income = loadMonthlyIncome(userId, accounts, selectedYear);
        MonthlyFigures cash = loadMonthlyExpense(userId, accounts, "CASH", selectedYear);
        MonthlyFigures bank = loadMonthlyExpense(userId, accounts, "BANK", selectedYear);
        buildMonthlyIncomeExpenseTable(monthlyIncomeExpenseBox, income, cash, bank, userId, accounts, selectedYear);
    }

    private void refreshYearCombo(Long userId) {
        List<Integer> years = monthlyExpenseOverrideService.getAvailableYears(userId);
        if (!years.contains(selectedYear)) selectedYear = LocalDate.now().getYear();
        updatingYearCombo = true;
        try {
            monthlyYearCombo.getItems().setAll(years);
            monthlyYearCombo.setValue(selectedYear);
        } finally {
            updatingYearCombo = false;
        }
    }

    /** Monthly Bank + Cash income (index 0 = Jan), base for the expense %. Only the current month is recalculated. */
    private MonthlyFigures loadMonthlyIncome(Long userId, List<Account> accounts, int year) {
        LocalDate today = LocalDate.now();
        int currentMonth = year == today.getYear() ? today.getMonthValue() : -1;
        Map<Integer, MonthlyExpenseOverride> records = monthlyExpenseOverrideService.getIncomeRecordsForYear(userId, year);

        MonthlyFigures income = new MonthlyFigures();
        for (int month = 1; month <= 12; month++) {
            MonthlyExpenseOverride existing = records.get(month);
            boolean isManual = existing != null && Boolean.TRUE.equals(existing.getIsIncomeManual());
            if (month == currentMonth && !isManual) {
                BigDecimal calculated = monthlyExpenseOverrideService.calculateIncome(userId, accounts, YearMonth.of(year, month));
                monthlyExpenseOverrideService.autoSaveIncome(userId, year, month, calculated);
                income.amounts[month - 1] = calculated;
            } else {
                income.amounts[month - 1] = existing != null ? existing.getIncomeAmount() : BigDecimal.ZERO;
            }
            income.manual[month - 1] = isManual;
        }
        return income;
    }

    private static final class MonthlyFigures {
        final BigDecimal[] amounts = new BigDecimal[12];
        final boolean[] manual = new boolean[12];
    }

    /** Name on top, amount below it (two lines). */
    private static VBox nameAmountRow(Label name, Label amount) {
        return new VBox(2, name, amount);
    }

    private void buildBalanceCards(Long userId) {
        balanceCardsBox.getChildren().clear();
        List<HBox> cards = new ArrayList<>();
        List<AccountType> types = accountTypeService.getAccountTypesByUserId(userId);
        for (AccountType at : types) {
            BigDecimal balance = accountService.getBalanceByAccountType(userId, at);
            if (balance.compareTo(BigDecimal.ZERO) == 0) continue;

            Label badge = new Label(initials(at.getName()));
            badge.getStyleClass().addAll("dash-badge", paletteClass(at.getName()));
            com.finance.util.BanglaFont.apply(badge);

            Label typeLabel = new Label(at.getName());
            typeLabel.getStyleClass().add("dash-account-type");
            com.finance.util.BanglaFont.apply(typeLabel);

            Label amtLabel = new Label(fmt(balance));
            amtLabel.getStyleClass().add("dash-account-amount");

            VBox textBox = nameAmountRow(typeLabel, amtLabel);
            HBox.setHgrow(textBox, Priority.ALWAYS);
            HBox card = new HBox(10, badge, textBox);
            card.setAlignment(Pos.CENTER_LEFT);
            card.getStyleClass().add("dash-account-card");
            card.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(card, Priority.ALWAYS);
            cards.add(card);
        }
        cards.add(buildTotalCard(userId));

        // at most CARDS_PER_ROW per row, in the same 4 columns (and gap) as the cards below, so the edges line up
        for (int i = 0; i < cards.size(); i += CARDS_PER_ROW) {
            GridPane row = new GridPane();
            row.setHgap(5);
            for (double pct : CARD_COLUMN_PERCENT) {
                ColumnConstraints cc = new ColumnConstraints();
                cc.setPercentWidth(pct);
                cc.setMinWidth(10);
                row.getColumnConstraints().add(cc);
            }
            List<HBox> part = cards.subList(i, Math.min(i + CARDS_PER_ROW, cards.size()));
            for (int c = 0; c < part.size(); c++) {
                HBox card = part.get(c);
                card.setMinWidth(0);
                card.setPrefWidth(0);
                card.setMaxWidth(Double.MAX_VALUE);
                row.add(card, c, 0);
            }
            balanceCardsBox.getChildren().add(row);
        }
    }

    /** Sum of the accounts the user ticked in the picker; always shown so the picker stays reachable. */
    private HBox buildTotalCard(Long userId) {
        List<Account> accounts = accountService.getOpenAccountsByUserId(userId);
        BigDecimal total = BigDecimal.ZERO;
        int count = 0;
        for (Account a : accounts) {
            if (Boolean.TRUE.equals(a.getIncludeInTotal())) {
                total = total.add(a.getBalance());
                count++;
            }
        }

        Label badge = new Label("Σ");
        badge.getStyleClass().addAll("dash-badge", "badge-teal");

        Label titleLabel = new Label(count == 0 ? "TOTAL (select accounts)"
                : "TOTAL (" + count + (count == 1 ? " account)" : " accounts)"));
        titleLabel.getStyleClass().add("dash-account-type");

        Label amtLabel = new Label(fmt(total));
        amtLabel.getStyleClass().add("dash-account-amount");

        Button editBtn = new Button("+");
        editBtn.getStyleClass().add("dash-total-add-btn");
        Tooltip.install(editBtn, tip("Add or remove accounts in this Total"));
        editBtn.setOnAction(e -> handleChooseTotalAccounts(userId, accounts));

        VBox textBox = nameAmountRow(titleLabel, amtLabel);
        HBox.setHgrow(textBox, Priority.ALWAYS);
        HBox card = new HBox(10, badge, textBox, editBtn);
        card.setAlignment(Pos.CENTER_LEFT);
        // dash-total-card is only a styling hook, so a theme can show the Total card differently
        card.getStyleClass().addAll("dash-account-card", "dash-total-card");
        card.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    private void handleChooseTotalAccounts(Long userId, List<Account> accounts) {
        VBox list = new VBox(8);
        Map<Long, CheckBox> boxes = new LinkedHashMap<>();
        for (Account a : accounts) {
            CheckBox box = new CheckBox(a.getName() + " (" + a.getAccountType().getName() + ")  —  " + fmt(a.getBalance()));
            box.setSelected(Boolean.TRUE.equals(a.getIncludeInTotal()));
            boxes.put(a.getId(), box);
            list.getChildren().add(box);
        }
        if (accounts.isEmpty()) list.getChildren().add(new Label("No accounts yet."));

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(360);
        scroll.setPrefViewportHeight(Math.min(230, 27.0 * Math.max(accounts.size(), 1) + 10));

        Alert dialog = new com.finance.util.AppAlert(Alert.AlertType.CONFIRMATION);
        dialog.setTitle("Total - choose accounts");
        dialog.setHeaderText(null);
        dialog.setGraphic(null);
        // own OK / Cancel row: equal width, side by side, spanning the list width (the standard button bar right-aligns them)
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
        // a hidden Cancel keeps the window X button working (a dialog with no button types cannot be closed by X)
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.CANCEL);
        javafx.scene.Node hiddenCancel = dialog.getDialogPane().lookupButton(ButtonType.CANCEL);
        hiddenCancel.setVisible(false);
        hiddenCancel.setManaged(false);
        javafx.scene.Node standardBar = dialog.getDialogPane().lookup(".button-bar");
        if (standardBar != null) { standardBar.setVisible(false); standardBar.setManaged(false); }
        dialog.getDialogPane().setContent(new VBox(10, new Label("Tick the accounts to add up:"), scroll,
                new HBox(10, okBtn, cancelBtn)));
        dialog.showAndWait().ifPresent(btn -> {
            if (btn != ButtonType.OK) return;
            java.util.Set<Long> chosen = new java.util.HashSet<>();
            boxes.forEach((id, box) -> { if (box.isSelected()) chosen.add(id); });
            accountService.setAccountsIncludedInTotal(userId, chosen);
            refreshDashboard();
        });
    }

    private void buildRecentTransactions(Long userId, List<Account> accounts) {
        Map<Long, Account> accountsById = new LinkedHashMap<>();
        for (Account a : accounts) accountsById.put(a.getId(), a);
        Map<Long, Category> categoriesById = new LinkedHashMap<>();
        for (Category c : categoryService.getCategoriesByUserId(userId)) categoriesById.put(c.getId(), c);

        List<Transaction> recent = transactionService.getTransactionsByUserId(userId);
        recentTxBox.getChildren().clear();

        if (recent.isEmpty()) {
            Label empty = new Label("No transactions yet");
            empty.getStyleClass().add("dash-section-hint");
            recentTxBox.getChildren().add(empty);
            return;
        }

        int limit = Math.min(3, recent.size());
        for (int i = 0; i < limit; i++) {
            Transaction tx = recent.get(i);
            recentTxBox.getChildren().add(buildTxRow(tx, accountsById, categoriesById));
        }
    }

    private HBox buildTxRow(Transaction tx, Map<Long, Account> accountsById, Map<Long, Category> categoriesById) {
        String glyph;
        String iconClass;
        String amountClass;
        String title;
        String amountText;

        if (tx.getType() == Transaction.TransactionType.INCOME) {
            glyph = "+"; iconClass = "dash-tx-icon-in"; amountClass = "dash-tx-amount-pos";
            Category c = categoriesById.get(tx.getCategoryId());
            title = c != null ? c.getName() : "Income";
            amountText = "+" + fmt(tx.getAmount());
        } else if (tx.getType() == Transaction.TransactionType.EXPENSE) {
            glyph = "−"; iconClass = "dash-tx-icon-out"; amountClass = "dash-tx-amount-neg";
            Category c = categoriesById.get(tx.getCategoryId());
            title = c != null ? c.getName() : "Expense";
            amountText = "-" + fmt(tx.getAmount());
        } else {
            glyph = "\u21C4"; iconClass = "dash-tx-icon-transfer"; amountClass = "dash-tx-amount-neutral";
            title = "Transfer";
            amountText = fmt(tx.getAmount());
        }

        Label icon = new Label(glyph);
        icon.getStyleClass().addAll("dash-tx-icon", iconClass);

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("dash-tx-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label amountLabel = new Label(amountText);
        amountLabel.getStyleClass().add(amountClass);

        HBox row = new HBox(10, icon, titleLabel, spacer, amountLabel);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("dash-tx-row");
        return row;
    }

    /** Bank + Cash only, same as the Net worth card. Transfers are excluded. */
    private void buildExpenseRing(Long userId, List<Account> accounts, LocalDate monthStart, LocalDate today) {
        List<Long> bankAndCashIds = new ArrayList<>();
        for (Account a : accounts) {
            String atName = a.getAccountType().getName();
            if ("BANK".equalsIgnoreCase(atName) || "CASH".equalsIgnoreCase(atName)) bankAndCashIds.add(a.getId());
        }
        BigDecimal mInc = transactionService.getIncomeByAccountIds(userId, bankAndCashIds, monthStart, today);
        BigDecimal mExp = transactionService.getEffectiveExpense(userId, accounts, "BANK", monthStart, today)
                .add(transactionService.getEffectiveExpense(userId, accounts, "CASH", monthStart, today));

        BigDecimal pctPrecise;
        if (mInc.compareTo(BigDecimal.ZERO) <= 0) {
            pctPrecise = mExp.compareTo(BigDecimal.ZERO) > 0 ? BigDecimal.valueOf(100) : BigDecimal.ZERO;
        } else {
            pctPrecise = mExp.divide(mInc, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100));
            if (pctPrecise.compareTo(BigDecimal.valueOf(100)) > 0) pctPrecise = BigDecimal.valueOf(100);
            if (pctPrecise.compareTo(BigDecimal.ZERO) < 0) pctPrecise = BigDecimal.ZERO;
        }
        int pct = pctPrecise.setScale(0, RoundingMode.HALF_UP).intValue();
        if (expenseRingLabel != null) expenseRingLabel.setText(pctPrecise.setScale(2, RoundingMode.HALF_UP).toPlainString() + "%");
        if (expenseRingStack == null) return;

        ringPercent = pct;
        installRing();
        drawRing();
    }

    /** Percent shown by the ring (0-100). */
    private int ringPercent;
    private StackPane ringOwner; // the controller is a singleton, every FXML load brings a new stack pane
    private Circle ringTrack;
    private Circle ringProgress;

    /**
     * The ring takes its size from the stack pane (-fx-pref-width, -fx-padding and the circles -fx-stroke-width all
     * come from CSS), so a theme sets the ring size in its stylesheet. It is redrawn when the pane is laid out.
     */
    private void installRing() {
        if (ringOwner == expenseRingStack) return;
        ringOwner = expenseRingStack;
        ringTrack = new Circle();
        ringTrack.getStyleClass().add("dash-ring-track");
        ringProgress = new Circle();
        ringProgress.getStyleClass().add("dash-ring-progress");
        ringProgress.setStrokeLineCap(StrokeLineCap.ROUND);
        ringProgress.setRotate(-90);
        expenseRingStack.getChildren().add(0, ringProgress);
        expenseRingStack.getChildren().add(0, ringTrack);
        expenseRingStack.widthProperty().addListener((o, a, b) -> drawRing());
        expenseRingStack.heightProperty().addListener((o, a, b) -> drawRing());
        ringProgress.strokeWidthProperty().addListener((o, a, b) -> drawRing());
        expenseRingStack.paddingProperty().addListener((o, a, b) -> drawRing());
    }

    private void drawRing() {
        if (ringTrack == null || expenseRingStack == null) return;
        javafx.geometry.Insets pad = expenseRingStack.getPadding();
        double box = Math.min(expenseRingStack.getWidth() - pad.getLeft() - pad.getRight(),
                expenseRingStack.getHeight() - pad.getTop() - pad.getBottom());
        if (box <= 0) box = 46; // before the first layout: the old fixed size
        double radius = Math.max(1, (box - ringProgress.getStrokeWidth()) / 2);
        ringTrack.setRadius(radius);
        ringProgress.setRadius(radius);
        double circumference = 2 * Math.PI * radius;
        double dash = Math.max(0.01, circumference * ringPercent / 100.0);
        ringProgress.getStrokeDashArray().setAll(dash, circumference);
    }

    private void buildTopExpense(Long userId, List<Account> accounts, LocalDate monthStart, LocalDate today) {
        List<Long> bankAndCashIds = new ArrayList<>();
        for (Account a : accounts) {
            String atName = a.getAccountType().getName();
            if ("BANK".equalsIgnoreCase(atName) || "CASH".equalsIgnoreCase(atName)) bankAndCashIds.add(a.getId());
        }

        List<Category> expenseCategories = categoryService.getExpenseCategories(userId);
        Category topCategory = null;
        BigDecimal topAmount = BigDecimal.ZERO;
        ObservableList<PieChart.Data> pieData = FXCollections.observableArrayList();
        boolean hasPie = dashExpensePieChart != null; // the pie chart is optional, a theme layout may leave it out
        for (Category c : expenseCategories) {
            BigDecimal amount = transactionService.getExpenseByCategoryForAccounts(userId, c.getId(), bankAndCashIds, monthStart, today);
            if (hasPie && amount.compareTo(BigDecimal.ZERO) > 0) {
                pieData.add(new PieChart.Data(c.getName(), amount.doubleValue()));
            }
            if (amount.compareTo(topAmount) > 0) { topAmount = amount; topCategory = c; }
        }
        if (hasPie) dashExpensePieChart.setData(pieData);

        for (PieChart.Data slice : pieData) {
            if (slice.getNode() == null) continue;
            Tooltip tooltip = new Tooltip(slice.getName() + "\n" + fmt(BigDecimal.valueOf(slice.getPieValue())));
            Tooltip.install(slice.getNode(), tooltip);
        }

        // own legend (names at the left): the dot uses the same style classes as the slice, so the colour matches
        if (dashPieLegend != null) {
            dashPieLegend.getChildren().clear();
            int i = 0;
            // two columns: the first column gets the larger half of the names
            int perLine = Math.max(1, (pieData.size() + 1) / 2);
            VBox line1 = new VBox(3);
            VBox line2 = new VBox(3);
            line1.setMinWidth(0);
            line2.setMinWidth(0);
            HBox columns = new HBox(14, line1, line2);
            columns.setAlignment(Pos.CENTER_LEFT);
            dashPieLegend.getChildren().add(columns);
            for (PieChart.Data slice : pieData) {
                Region dot = new Region();
                dot.getStyleClass().addAll("chart-pie", "default-color" + (i % 8), "dash-pie-dot");
                Label name = new Label(slice.getName());
                name.setMinWidth(0);
                name.setGraphic(dot);
                name.setGraphicTextGap(6);
                name.getStyleClass().add("dash-pie-legend-item");
                (i < perLine ? line1 : line2).getChildren().add(name);
                i++;
            }
        }

        // a layout may show the name and the amount in two labels (topExpenseNameLabel, topExpenseAmountLabel)
        // or in the single combined topExpenseLabel; every one of them is optional
        String nameText = topCategory == null ? "No expense this month" : topCategory.getName();
        String amountText = topCategory == null ? null : fmt(topAmount);
        if (topExpenseNameLabel != null) {
            topExpenseNameLabel.setText(nameText);
            topExpenseNameLabel.getStyleClass().remove("dash-top-expense-none");
            if (topCategory == null) topExpenseNameLabel.getStyleClass().add("dash-top-expense-none");
            if (topExpenseAmountLabel != null) {
                topExpenseAmountLabel.setText(amountText == null ? "" : amountText);
                topExpenseAmountLabel.setVisible(amountText != null);
                topExpenseAmountLabel.setManaged(amountText != null);
            }
        }
        if (topExpenseLabel != null) {
            topExpenseLabel.setText(topCategory == null ? nameText : nameText + " — " + amountText);
        }
    }

    /** Given (LENT) and Taken (BORROWED) are not netted. Card is hidden when both are empty and nothing is left to donate. */
    private void buildLoans(Long userId) {
        List<LoanService.PersonSummary> summaries = loanService.getPersonSummaries(userId);
        List<LoanService.PersonSummary> given = new ArrayList<>();
        List<LoanService.PersonSummary> taken = new ArrayList<>();
        for (LoanService.PersonSummary ps : summaries) {
            if (ps.getLentRemaining().compareTo(BigDecimal.ZERO) > 0) given.add(ps);
            if (ps.getBorrowedRemaining().compareTo(BigDecimal.ZERO) > 0) taken.add(ps);
        }
        given.sort((a, b) -> b.getLentRemaining().compareTo(a.getLentRemaining()));
        taken.sort((a, b) -> b.getBorrowedRemaining().compareTo(a.getBorrowedRemaining()));

        loansBox.getChildren().clear();
        loansTotalBox.getChildren().clear();
        boolean hasDonate = buildLeftToDonate(userId);
        boolean showLoans = !given.isEmpty() || !taken.isEmpty() || hasDonate;
        loansCard.setVisible(showLoans);
        loansCard.setManaged(showLoans); // no empty grid cell while the card is hidden
        fitGridColumns();
        if (!showLoans) return;

        if (!given.isEmpty()) {
            BigDecimal total = BigDecimal.ZERO;
            for (LoanService.PersonSummary ps : given) total = total.add(ps.getLentRemaining());
            Label givenTotal = new Label(fmt(total));
            givenTotal.getStyleClass().add("dash-tx-amount-pos");
            if (!com.finance.util.MacPage.active()) Tooltip.install(givenTotal, new Tooltip("Total given - still to receive"));
            loansTotalBox.getChildren().add(givenTotal);
        }
        if (!taken.isEmpty()) {
            BigDecimal total = BigDecimal.ZERO;
            for (LoanService.PersonSummary ps : taken) total = total.add(ps.getBorrowedRemaining());
            if (!given.isEmpty()) loansTotalBox.getChildren().add(new Label("/"));
            Label takenTotal = new Label(fmt(total));
            takenTotal.getStyleClass().add("dash-tx-amount-neg");
            if (!com.finance.util.MacPage.active()) Tooltip.install(takenTotal, new Tooltip("Total taken - still to pay back"));
            loansTotalBox.getChildren().add(takenTotal);
        }

        if (!given.isEmpty()) {
            for (LoanService.PersonSummary ps : given) {
                BigDecimal repaid = ps.getTotalLent().subtract(ps.getLentRemaining());
                loansBox.getChildren().add(buildLoanPersonRow(ps.getPersonName(), ps.getLentRemaining(),
                        "dash-tx-amount-pos", "Given " + fmt(ps.getTotalLent()) + " · Repaid " + fmt(repaid)));
            }
        }
        if (!taken.isEmpty()) {
            for (LoanService.PersonSummary ps : taken) {
                BigDecimal repaid = ps.getTotalBorrowed().subtract(ps.getBorrowedRemaining());
                loansBox.getChildren().add(buildLoanPersonRow(ps.getPersonName(), ps.getBorrowedRemaining(),
                        "dash-tx-amount-neg", "Taken " + fmt(ps.getTotalBorrowed()) + " · Repaid " + fmt(repaid)));
            }
        }
    }

    /** What is left of the bank interest to donate (Interest Fund), styled like "Top expense". Click opens the
     *  Interest Fund tab. Shows nothing and returns false when nothing is left to donate. */
    private boolean buildLeftToDonate(Long userId) {
        if (donateBox == null) return false;
        donateBox.getChildren().clear();
        TransactionService.InterestFundSummary s = transactionService.getInterestFundSummary(userId);
        boolean show = s.remaining().signum() > 0;
        donateBox.setVisible(show);
        donateBox.setManaged(show);
        if (!show) return false;

        VBox text = new VBox(styledLabel("Left To Donate", "dash-top-expense-label"),
                styledLabel(fmt(s.remaining()), "dash-top-expense-value"));
        text.setCursor(javafx.scene.Cursor.HAND);
        // consumed, so the loans card under it does not also open the Loans tab
        text.setOnMouseClicked(e -> {
            e.consume();
            dashboardController.goToInterestFundTab();
        });
        String extra = s.extraGiven().signum() > 0 ? " · Extra given " + fmt(s.extraGiven()) : "";
        if (!com.finance.util.MacPage.active()) Tooltip.install(text, tip((s.opening().signum() != 0 ? "Opening " + fmt(s.opening()) + " · " : "") + "Interest " + fmt(s.totalInterest()) + " · Donated " + fmt(s.totalDonated()) + extra
                + "\nClick to open the Interest Fund"));
        donateBox.getChildren().addAll(new javafx.scene.control.Separator(), text);
        return true;
    }

    /** Original percent widths of the summary grid columns, kept so the columns can be re-fitted each refresh. */
    private double[] gridPercents;
    private javafx.scene.layout.GridPane gridOwner;

    /** Columns whose cards are all hidden (unmanaged) give their width to the others, so no empty gap stays. */
    private void fitGridColumns() {
        if (!(loansCard.getParent() instanceof javafx.scene.layout.GridPane)) return;
        javafx.scene.layout.GridPane grid = (javafx.scene.layout.GridPane) loansCard.getParent();
        List<javafx.scene.layout.ColumnConstraints> cols = grid.getColumnConstraints();
        if (cols.isEmpty()) return;
        if (gridPercents == null || gridOwner != grid) { // singleton controller: a new FXML load brings a new grid
            gridOwner = grid;
            gridPercents = new double[cols.size()];
            for (int c = 0; c < cols.size(); c++) gridPercents[c] = cols.get(c).getPercentWidth();
        }
        if (gridPercents.length != cols.size()) return;
        double[] shown = new double[cols.size()];
        double total = 0;
        for (int c = 0; c < cols.size(); c++) {
            boolean used = false;
            for (javafx.scene.Node n : grid.getChildren()) {
                Integer col = javafx.scene.layout.GridPane.getColumnIndex(n);
                if ((col == null ? 0 : col) == c && n.isManaged()) { used = true; break; }
            }
            shown[c] = used ? gridPercents[c] : 0;
            total += shown[c];
        }
        if (total <= 0) return;
        for (int c = 0; c < cols.size(); c++) {
            cols.get(c).setPercentWidth(shown[c] * 100.0 / total);
            cols.get(c).setMinWidth(shown[c] > 0 ? 10 : 0);
        }
    }

    private HBox buildLoanPersonRow(String name, BigDecimal remaining, String amountClass, String detail) {
        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("dash-tx-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label amountLabel = new Label(fmt(remaining));
        amountLabel.getStyleClass().add(amountClass);
        HBox row = new HBox(6, nameLabel, spacer, amountLabel);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("dash-tx-row");
        if (!com.finance.util.MacPage.active()) Tooltip.install(row, new Tooltip(detail));
        return row;
    }

    /** Monthly expense by account type. Only the current month is recalculated; other months show the saved value, so they freeze. */
    private MonthlyFigures loadMonthlyExpense(Long userId, List<Account> accounts, String typeName, int year) {
        LocalDate today = LocalDate.now();
        int currentMonth = year == today.getYear() ? today.getMonthValue() : -1;
        Map<Integer, MonthlyExpenseOverride> records = monthlyExpenseOverrideService.getRecordsForYear(userId, typeName, year);

        MonthlyFigures expense = new MonthlyFigures();
        for (int month = 1; month <= 12; month++) {
            YearMonth ym = YearMonth.of(year, month);
            MonthlyExpenseOverride existing = records.get(month);
            boolean isManual = existing != null && Boolean.TRUE.equals(existing.getIsManual());
            if (month == currentMonth && !isManual) {
                BigDecimal calculated = transactionService.getEffectiveExpense(userId, accounts, typeName, ym.atDay(1), ym.atEndOfMonth());
                monthlyExpenseOverrideService.autoSaveCurrentMonth(userId, typeName, year, month, calculated);
                expense.amounts[month - 1] = calculated;
            } else {
                expense.amounts[month - 1] = existing != null ? existing.getAmount() : BigDecimal.ZERO;
            }
            expense.manual[month - 1] = isManual;
        }
        return expense;
    }

    /** % = (Cash + Bank) / Income * 100. */
    private void buildMonthlyIncomeExpenseTable(VBox container, MonthlyFigures income, MonthlyFigures cash,
                                                MonthlyFigures bank, Long userId, List<Account> accounts, int year) {
        container.getChildren().clear();
        // pull the columns in a little from the card edges (the right-most "%" no longer touches the border)
        container.setPadding(new javafx.geometry.Insets(0, 30, 0, 10));
        HBox head = buildMonthlyColumnsRow(
                monthCell("Month", "dash-table-head"),
                cell(styledLabel("Income (Bank + Cash)", "dash-table-head"), true),
                cell(styledLabel("Cash Expense", "dash-table-head"), true),
                cell(styledLabel("Bank Expense", "dash-table-head"), true),
                cell(styledLabel("Cash + Bank Expense", "dash-table-head"), false),
                cell(styledLabel("%", "dash-table-head"), false),
                "dash-monthly-row");
        head.getStyleClass().add("dash-monthly-row-head");
        container.getChildren().add(head);

        BigDecimal[] combined = new BigDecimal[12];
        for (int month = 1; month <= 12; month++) {
            YearMonth ym = YearMonth.of(year, month);
            int i = month - 1;
            BigDecimal monthIncome = income.amounts[i];
            BigDecimal cashAmount = cash.amounts[i];
            BigDecimal bankAmount = bank.amounts[i];
            combined[i] = cashAmount.add(bankAmount);

            HBox row = buildMonthlyColumnsRow(
                    monthCell(ym.format(MONTH_FMT).toUpperCase(Locale.ENGLISH), "dash-card-label"),
                    editableCell(monthIncome, income.manual[i], "total income",
                            () -> handleRecalculateIncome(ym, monthIncome, userId, accounts),
                            () -> handleEditMonthlyIncome(ym, monthIncome, userId)),
                    editableCell(cashAmount, cash.manual[i], "CASH expense",
                            () -> handleRecalculateMonth(ym, "CASH", cashAmount, userId, accounts),
                            () -> handleEditMonthlyExpense(ym, "CASH", cashAmount, userId)),
                    editableCell(bankAmount, bank.manual[i], "BANK expense",
                            () -> handleRecalculateMonth(ym, "BANK", bankAmount, userId, accounts),
                            () -> handleEditMonthlyExpense(ym, "BANK", bankAmount, userId)),
                    cell(styledLabel(fmt(combined[i]), "dash-card-label"), false),
                    cell(buildPctLabel(combined[i], monthIncome), false),
                    "dash-monthly-row");
            if (month % 2 == 0) row.getStyleClass().add("dash-monthly-row-alt");
            container.getChildren().add(row);
        }

        BigDecimal totalIncome = sum(income.amounts);
        BigDecimal totalCash = sum(cash.amounts);
        BigDecimal totalBank = sum(bank.amounts);
        BigDecimal totalCombined = sum(combined);
        container.getChildren().add(buildMonthlySummaryRow("Total", totalIncome, totalCash, totalBank, totalCombined,
                buildPctLabel(totalCombined, totalIncome), "dash-monthly-row-total"));
        container.getChildren().add(buildMonthlySummaryRow("AVG", avg(totalIncome), avg(totalCash), avg(totalBank),
                avg(totalCombined), null, "dash-monthly-row-avg"));
    }

    /** pctLabel is null for AVG. */
    private HBox buildMonthlySummaryRow(String label, BigDecimal income, BigDecimal cash, BigDecimal bank,
                                        BigDecimal combined, Label pctLabel, String rowStyleClass) {
        return buildMonthlyColumnsRow(
                monthCell(label, "dash-card-title"),
                cell(styledLabel(fmt(income), "dash-card-title"), true),
                cell(styledLabel(fmt(cash), "dash-card-title"), true),
                cell(styledLabel(fmt(bank), "dash-card-title"), true),
                cell(styledLabel(fmt(combined), "dash-card-title"), false),
                cell(pctLabel != null ? pctLabel : new Label(""), false),
                rowStyleClass);
    }

    private HBox buildMonthlyColumnsRow(Label month, HBox income, HBox cash, HBox bank, HBox combined, HBox pct,
                                        String rowStyleClass) {
        HBox row = new HBox(12, month, income, cash, bank, combined, pct);
        row.getStyleClass().add(rowStyleClass);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private HBox editableCell(BigDecimal amount, boolean manual, String what, Runnable onRecalculate, Runnable onEdit) {
        Label valueLabel = styledLabel(fmt(amount), manual ? "dash-monthly-value-saved" : "dash-card-label");
        if (manual && !com.finance.util.MacPage.active()) {
            Tooltip.install(valueLabel, new Tooltip("Manually saved value — overrides the calculated total"));
        }

        Button recalcBtn = monthlyButton("↻");
        if (manual) {
            recalcBtn.setVisible(false);
        } else {
            Tooltip.install(recalcBtn, tip("Restore"));
            recalcBtn.setOnAction(e -> onRecalculate.run());
        }

        Button editBtn = monthlyButton("✎");
        Tooltip.install(editBtn, tip("Edit"));
        editBtn.setOnAction(e -> onEdit.run());

        return cell(valueLabel, recalcBtn, editBtn);
    }

    /** The Mac theme draws the monthly table as its design does: the buttons stand left of the amount. */
    private static boolean macLayout() {
        return com.finance.theme.ThemeManager.getCurrent() == com.finance.theme.ThemeManager.Theme.MAC;
    }

    private HBox cell(Label label, boolean buttonSpace) {
        // buttons on the left do not move the right edge of an amount, so a Mac heading or total needs no spacer
        if (macLayout()) return cell(label, null, null);
        return buttonSpace ? cell(label, hiddenButton("↻"), hiddenButton("✎")) : cell(label, null, null);
    }

    private HBox cell(Label label, Button recalcBtn, Button editBtn) {
        label.setMaxWidth(Double.MAX_VALUE);
        label.setAlignment(Pos.CENTER_RIGHT);
        HBox.setHgrow(label, Priority.ALWAYS);
        HBox cell = new HBox(4, label);
        if (recalcBtn != null) {
            if (macLayout()) cell.getChildren().addAll(0, List.of(recalcBtn, editBtn));
            else cell.getChildren().addAll(recalcBtn, editBtn);
        }
        cell.setAlignment(Pos.CENTER_RIGHT);
        cell.setPrefWidth(VALUE_COL_WIDTH);
        cell.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(cell, Priority.ALWAYS);
        return cell;
    }

    private Label monthCell(String text, String styleClass) {
        Label label = styledLabel(text, styleClass);
        label.setMinWidth(Region.USE_PREF_SIZE);
        label.setPrefWidth(MONTH_COL_WIDTH);
        return label;
    }

    private Label styledLabel(String text, String styleClass) {
        Label label = new Label(text);
        label.getStyleClass().add(styleClass);
        return label;
    }

    private Button hiddenButton(String text) {
        Button button = monthlyButton(text);
        button.setVisible(false);
        return button;
    }

    /** Monthly table button; restore and edit get their own colour and size so they are easy to tell apart. */
    private Button monthlyButton(String glyph) {
        Button button = new Button(glyph);
        button.getStyleClass().addAll("dash-monthly-edit-btn",
                "↻".equals(glyph) ? "dash-monthly-restore-btn" : "dash-monthly-pen-btn");
        return button;
    }

    /** Tooltip that appears quickly; its font is fixed because a tooltip otherwise inherits the font of its button. */
    private Tooltip tip(String text) {
        Tooltip tooltip = new Tooltip(text);
        tooltip.setStyle("-fx-font-size: 12; -fx-font-weight: normal;");
        tooltip.setShowDelay(Duration.millis(150));
        return tooltip;
    }

    private void handleRecalculateIncome(YearMonth ym, BigDecimal currentAmount, Long userId, List<Account> accounts) {
        BigDecimal recalculated = monthlyExpenseOverrideService.calculateIncome(userId, accounts, ym);
        if (recalculated.compareTo(currentAmount) == 0) {
            com.finance.util.AppDialogs.info("Recalculate",
                    ym.format(FULL_MONTH_FMT) + " — income is already up to date (" + fmt(currentAmount) + ").");
            return;
        }
        Alert confirm = new com.finance.util.AppAlert(Alert.AlertType.CONFIRMATION,
                ym.format(FULL_MONTH_FMT) + " — total income\n\n"
                        + "Saved now:      " + fmt(currentAmount) + "\n"
                        + "Recalculated:  " + fmt(recalculated) + "\n\nUpdate to the recalculated figure?");
        confirm.setTitle("Recalculate");
        confirm.setHeaderText(null);
        confirm.showAndWait().ifPresent(btn -> {
            if (btn != ButtonType.OK) return;
            monthlyExpenseOverrideService.recalculateIncome(userId, accounts, ym.getYear(), ym.getMonthValue());
            refreshDashboard();
        });
    }

    private void handleEditMonthlyIncome(YearMonth ym, BigDecimal currentAmount, Long userId) {
        TextInputDialog dialog = new com.finance.util.AppTextInputDialog(currentAmount.setScale(2, RoundingMode.HALF_UP).toPlainString());
        com.finance.util.AmountInput.limit(dialog.getEditor());
        dialog.setTitle("Save month's actual income");
        dialog.setHeaderText(null);
        dialog.setContentText(ym.format(FULL_MONTH_FMT) + " — total income (৳):");
        dialog.showAndWait().ifPresent(input -> {
            BigDecimal parsed;
            try {
                parsed = new BigDecimal(input.trim());
            } catch (NumberFormatException ex) {
                showValidationError("Please enter a valid amount (e.g. 85000 or 85000.00).");
                return;
            }
            if (parsed.compareTo(BigDecimal.ZERO) < 0) {
                showValidationError("Amount cannot be negative.");
                return;
            }
            monthlyExpenseOverrideService.saveManualIncome(userId, ym.getYear(), ym.getMonthValue(), parsed);
            refreshDashboard();
        });
    }

    private void handleRecalculateMonth(YearMonth ym, String typeName, BigDecimal currentAmount, Long userId, List<Account> accounts) {
        BigDecimal recalculated = transactionService.getEffectiveExpense(userId, accounts, typeName, ym.atDay(1), ym.atEndOfMonth());
        if (recalculated.compareTo(currentAmount) == 0) {
            com.finance.util.AppDialogs.info("Recalculate",
                    ym.format(FULL_MONTH_FMT) + " — " + typeName + " is already up to date (" + fmt(currentAmount) + ").");
            return;
        }
        Alert confirm = new com.finance.util.AppAlert(Alert.AlertType.CONFIRMATION,
                ym.format(FULL_MONTH_FMT) + " — " + typeName + " expense\n\n"
                        + "Saved now:      " + fmt(currentAmount) + "\n"
                        + "Recalculated:  " + fmt(recalculated) + "\n\nUpdate to the recalculated figure?");
        confirm.setTitle("Recalculate");
        confirm.setHeaderText(null);
        confirm.showAndWait().ifPresent(btn -> {
            if (btn != ButtonType.OK) return;
            monthlyExpenseOverrideService.recalculateMonth(userId, accounts, typeName, ym.getYear(), ym.getMonthValue());
            refreshDashboard();
        });
    }

    private void handleEditMonthlyExpense(YearMonth ym, String typeName, BigDecimal currentAmount, Long userId) {
        TextInputDialog dialog = new com.finance.util.AppTextInputDialog(currentAmount.setScale(2, RoundingMode.HALF_UP).toPlainString());
        com.finance.util.AmountInput.limit(dialog.getEditor());
        dialog.setTitle("Save month's actual expense");
        dialog.setHeaderText(null);
        dialog.setContentText(ym.format(FULL_MONTH_FMT) + " — " + typeName + " expense (৳):");
        dialog.showAndWait().ifPresent(input -> {
            BigDecimal parsed;
            try {
                parsed = new BigDecimal(input.trim());
            } catch (NumberFormatException ex) {
                showValidationError("Please enter a valid amount (e.g. 47780 or 47780.00).");
                return;
            }
            if (parsed.compareTo(BigDecimal.ZERO) < 0) {
                showValidationError("Amount cannot be negative.");
                return;
            }
            monthlyExpenseOverrideService.saveManualOverride(userId, typeName, ym.getYear(), ym.getMonthValue(), parsed);
            refreshDashboard();
        });
    }

    private void showValidationError(String message) {
        com.finance.util.AppDialogs.error("Invalid amount", message);
    }

    /** "-" when there was no income. Not capped at 100. */
    private Label buildPctLabel(BigDecimal expense, BigDecimal income) {
        boolean hasIncome = income != null && income.compareTo(BigDecimal.ZERO) > 0;
        String text = hasIncome
                ? expense.multiply(BigDecimal.valueOf(100)).divide(income, 2, RoundingMode.HALF_UP).toPlainString() + "%"
                : "-";
        Label label = styledLabel(text, "dash-monthly-pct");
        if (hasIncome && expense.compareTo(income) > 0) label.getStyleClass().add("dash-monthly-pct-over");
        return label;
    }

    private BigDecimal sum(BigDecimal[] values) {
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal v : values) total = total.add(v);
        return total;
    }

    private BigDecimal avg(BigDecimal yearTotal) {
        return yearTotal.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
    }

    private String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        String trimmed = name.trim();
        return trimmed.substring(0, 1).toUpperCase(Locale.ENGLISH);
    }

    private String paletteClass(String name) {
        int idx = Math.abs((name == null ? "" : name).hashCode()) % BADGE_PALETTE.length;
        return BADGE_PALETTE[idx];
    }

    private String fmt(BigDecimal v) { return com.finance.util.UiFormat.money(v); }
}
