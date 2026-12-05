package com.finance.service;

import com.finance.entity.Account;
import com.finance.entity.Transaction;
import com.finance.entity.InterestFundOpening;
import com.finance.repository.AccountRepository;
import com.finance.repository.InterestFundOpeningRepository;
import com.finance.repository.LoanRepository;
import com.finance.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/** Interest Fund: totals never go below 0, over-limit is only reported, flags do not touch balances. */
@ExtendWith(MockitoExtension.class)
class InterestFundTest {

    @Mock private TransactionRepository transactionRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private AccountService accountService;
    @Mock private LoanRepository loanRepository;
    @Mock private InterestFundOpeningRepository openingRepository;

    @InjectMocks
    private TransactionService transactionService;

    private Account bank;

    @BeforeEach
    void setUp() {
        bank = Account.builder().id(1L).userId(1L).balance(new BigDecimal("1000.00")).build();
        lenient().when(accountRepository.findById(1L)).thenReturn(Optional.of(bank));
        lenient().when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(loanRepository.findByInitialTransactionId(any())).thenReturn(Optional.empty());
        lenient().when(openingRepository.findByUserId(1L)).thenReturn(Optional.empty());
        lenient().when(openingRepository.save(any(InterestFundOpening.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void fund(String interest, String donated) {
        when(transactionRepository.sumInterest(eq(1L), any(LocalDate.class))).thenReturn(new BigDecimal(interest));
        when(transactionRepository.sumDonation(eq(1L), any(LocalDate.class))).thenReturn(new BigDecimal(donated));
    }

    @Test
    void summary_remainingIsInterestMinusDonated() {
        fund("1000", "300");
        var s = transactionService.getInterestFundSummary(1L);
        assertThat(s.remaining()).isEqualByComparingTo("700");
        assertThat(s.extraGiven()).isEqualByComparingTo("0");
    }

    @Test
    void summary_overGiven_remainingIsZeroAndExtraShown() {
        fund("1000", "1200");
        var s = transactionService.getInterestFundSummary(1L);
        assertThat(s.remaining()).isEqualByComparingTo("0");
        assertThat(s.extraGiven()).isEqualByComparingTo("200");
    }

    @Test
    void summary_newInterestCancelsTheExtra() {
        fund("1500", "1200");
        var s = transactionService.getInterestFundSummary(1L);
        assertThat(s.remaining()).isEqualByComparingTo("300");
        assertThat(s.extraGiven()).isEqualByComparingTo("0");
    }

    @Test
    void donationOverLimit_reportsOnlyTheExcess() {
        fund("1000", "300");
        assertThat(transactionService.getDonationOverLimit(1L, new BigDecimal("500"), null)).isEqualByComparingTo("0");
        assertThat(transactionService.getDonationOverLimit(1L, new BigDecimal("900"), null)).isEqualByComparingTo("200");
    }

    @Test
    void donationOverLimit_whenAlreadyOverGiven_everythingIsExcess() {
        fund("1000", "1200");
        assertThat(transactionService.getDonationOverLimit(1L, new BigDecimal("50"), null)).isEqualByComparingTo("50");
    }

    @Test
    void donationOverLimit_editingADonationDoesNotCountItsOldAmountTwice() {
        fund("1000", "300");
        Transaction old = Transaction.builder().id(9L).userId(1L).type(Transaction.TransactionType.EXPENSE)
                .amount(new BigDecimal("300")).date(LocalDate.of(2026, 1, 1)).donation(true).build();
        when(transactionRepository.findById(9L)).thenReturn(Optional.of(old));
        assertThat(transactionService.getDonationOverLimit(1L, new BigDecimal("1000"), 9L)).isEqualByComparingTo("0");
    }

    @Test
    void recordIncome_withInterestTick_isFlaggedAndBalanceChangesOnlyOnce() {
        Transaction tx = transactionService.recordIncomeTransaction(
                1L, LocalDate.now(), new BigDecimal("100"), 1L, null, "FDR interest", true);
        assertThat(tx.isInterest()).isTrue();
        assertThat(bank.getBalance()).isEqualByComparingTo("1100.00");
    }

    @Test
    void recordIncome_withoutTick_isNotFlagged() {
        Transaction tx = transactionService.recordIncomeTransaction(
                1L, LocalDate.now(), new BigDecimal("100"), 1L, null, "salary", false);
        assertThat(tx.isInterest()).isFalse();
    }

    @Test
    void recordExpense_withDonationTick_isFlaggedAndOverLimitIsNotBlocked() {
        Transaction tx = transactionService.recordExpenseTransaction(
                1L, LocalDate.now(), new BigDecimal("400"), 1L, null, "mosque", true);
        assertThat(tx.isDonation()).isTrue();
        assertThat(bank.getBalance()).isEqualByComparingTo("600.00");
    }

    @Test
    void flags_onlyOnTheRightType_andNeverOnLoanMoney() {
        Transaction expense = Transaction.builder().id(5L).userId(1L).type(Transaction.TransactionType.EXPENSE)
                .amount(BigDecimal.TEN).build();
        Transaction income = Transaction.builder().id(6L).userId(1L).type(Transaction.TransactionType.INCOME)
                .amount(BigDecimal.TEN).loanId(3L).build();
        when(transactionRepository.findById(5L)).thenReturn(Optional.of(expense));
        when(transactionRepository.findById(6L)).thenReturn(Optional.of(income));

        assertThatThrownBy(() -> transactionService.setInterestFlag(5L, 1L, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> transactionService.setInterestFlag(6L, 1L, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(transactionService.setDonationFlag(5L, 1L, true).isDonation()).isTrue();
        assertThat(transactionService.setDonationFlag(5L, 1L, false).isDonation()).isFalse();
    }

    private void opening(String amount, LocalDate start) {
        when(openingRepository.findByUserId(1L)).thenReturn(Optional.of(
                InterestFundOpening.builder().userId(1L).amount(new BigDecimal(amount)).startDate(start).build()));
    }

    @Test
    void summary_openingIsAddedToTheFund() {
        opening("3430.64", LocalDate.of(2026, 12, 5));
        fund("500", "200");
        var s = transactionService.getInterestFundSummary(1L);
        assertThat(s.opening()).isEqualByComparingTo("3430.64");
        assertThat(s.openingStart()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(s.remaining()).isEqualByComparingTo("3730.64");
        assertThat(s.extraGiven()).isEqualByComparingTo("0");
    }

    @Test
    void summary_withoutOpening_worksAsBefore() {
        fund("1000", "300");
        var s = transactionService.getInterestFundSummary(1L);
        assertThat(s.opening()).isEqualByComparingTo("0");
        assertThat(s.openingStart()).isNull();
        assertThat(s.remaining()).isEqualByComparingTo("700");
    }

    @Test
    void summary_overGivenBeyondOpening_showsExtra() {
        opening("100", LocalDate.of(2026, 12, 5));
        fund("0", "250");
        var s = transactionService.getInterestFundSummary(1L);
        assertThat(s.remaining()).isEqualByComparingTo("0");
        assertThat(s.extraGiven()).isEqualByComparingTo("150");
    }

    @Test
    void donationOverLimit_countsTheOpening() {
        opening("1000", LocalDate.of(2026, 12, 5));
        fund("0", "0");
        assertThat(transactionService.getDonationOverLimit(1L, new BigDecimal("900"), null)).isEqualByComparingTo("0");
        assertThat(transactionService.getDonationOverLimit(1L, new BigDecimal("1200"), null)).isEqualByComparingTo("200");
    }

    @Test
    void sums_useTheStartDate() {
        LocalDate start = LocalDate.of(2026, 12, 5);
        opening("0", start);
        when(transactionRepository.sumInterest(1L, start)).thenReturn(new BigDecimal("10"));
        when(transactionRepository.sumDonation(1L, start)).thenReturn(new BigDecimal("4"));
        assertThat(transactionService.getInterestFundSummary(1L).remaining()).isEqualByComparingTo("6");
    }

    @Test
    void setOpening_createsThenChanges_andRejectsBadInput() {
        var created = transactionService.setInterestFundOpening(1L, new BigDecimal("3430.64"), LocalDate.of(2026, 12, 5));
        assertThat(created.getAmount()).isEqualByComparingTo("3430.64");
        assertThat(created.getUserId()).isEqualTo(1L);

        opening("3430.64", LocalDate.of(2026, 12, 5));
        var changed = transactionService.setInterestFundOpening(1L, new BigDecimal("3000"), LocalDate.of(2026, 12, 6));
        assertThat(changed.getAmount()).isEqualByComparingTo("3000");
        assertThat(changed.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 6));

        assertThatThrownBy(() -> transactionService.setInterestFundOpening(1L, null, LocalDate.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> transactionService.setInterestFundOpening(1L, BigDecimal.TEN, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unflaggedList_skipsTransactionsBeforeTheStartDate() {
        opening("0", LocalDate.of(2026, 12, 5));
        Transaction before = Transaction.builder().id(1L).userId(1L).type(Transaction.TransactionType.INCOME)
                .amount(BigDecimal.TEN).date(LocalDate.of(2026, 12, 4)).build();
        Transaction onDay = Transaction.builder().id(2L).userId(1L).type(Transaction.TransactionType.INCOME)
                .amount(BigDecimal.TEN).date(LocalDate.of(2026, 12, 5)).build();
        when(transactionRepository.findByUserIdAndTypeOrderByDateDescIdDesc(1L, Transaction.TransactionType.INCOME))
                .thenReturn(java.util.List.of(onDay, before));
        assertThat(transactionService.getUnflaggedForFund(1L, Transaction.TransactionType.INCOME))
                .containsExactly(onDay);
    }

    @Test
    void summary_negativeOpening_meansMoreWasGivenBefore() {
        opening("-500", LocalDate.of(2026, 12, 5));
        fund("200", "0");
        var s = transactionService.getInterestFundSummary(1L);
        assertThat(s.remaining()).isEqualByComparingTo("0");
        assertThat(s.extraGiven()).isEqualByComparingTo("300");
        assertThat(transactionService.getDonationOverLimit(1L, new BigDecimal("50"), null)).isEqualByComparingTo("50");
    }
}
