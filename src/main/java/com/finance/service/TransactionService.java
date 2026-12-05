package com.finance.service;

import com.finance.entity.Account;
import com.finance.entity.AccountLog;
import com.finance.entity.InterestFundOpening;
import com.finance.entity.Loan;
import com.finance.entity.Transaction;
import com.finance.repository.AccountRepository;
import com.finance.repository.InterestFundOpeningRepository;
import com.finance.repository.LoanRepository;
import com.finance.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional
public class TransactionService {
    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final AccountService accountService;
    private final LoanRepository loanRepository;
    private final InterestFundOpeningRepository openingRepository;

    public Transaction recordIncomeTransaction(Long userId, LocalDate date, BigDecimal amount,
                                               Long toAccountId, Long categoryId, String note) {
        return recordIncomeTransaction(userId, date, amount, toAccountId, categoryId, null, note);
    }

    /** Same as the 7-argument version; interest = true also counts the income in the Interest Fund. */
    public Transaction recordIncomeTransaction(Long userId, LocalDate date, BigDecimal amount,
                                               Long toAccountId, Long categoryId, String note, boolean interest) {
        Transaction tx = recordIncomeTransaction(userId, date, amount, toAccountId, categoryId, null, note);
        if (interest) {
            tx.setInterest(true);
            tx = transactionRepository.save(tx);
        }
        return tx;
    }

    public Transaction recordIncomeTransaction(Long userId, LocalDate date, BigDecimal amount,
                                               Long toAccountId, Long categoryId, Long transferTypeId, String note) {
        requirePositiveAmount(amount);
        Account toAccount = accountRepository.findById(toAccountId)
                .orElseThrow(() -> new IllegalArgumentException("To account not found"));
        if (!toAccount.getUserId().equals(userId)) throw new IllegalArgumentException("Account does not belong to user");
        accountService.requireOpen(toAccount);

        BigDecimal before = toAccount.getBalance();
        toAccount.setBalance(before.add(amount));
        accountRepository.save(toAccount);

        Transaction tx = transactionRepository.save(Transaction.builder()
                .userId(userId).date(date).type(Transaction.TransactionType.INCOME)
                .amount(amount).toAccountId(toAccountId).categoryId(categoryId)
                .transferTypeId(transferTypeId).note(note).build());

        accountService.logBalanceChange(toAccountId, userId, before, toAccount.getBalance(),
                AccountLog.ChangeType.CREDIT, AccountLog.ReferenceType.INCOME, tx.getId(), note);
        return tx;
    }

    public Transaction recordExpenseTransaction(Long userId, LocalDate date, BigDecimal amount,
                                                Long fromAccountId, Long categoryId, String note) {
        return recordExpenseTransaction(userId, date, amount, fromAccountId, categoryId, null, note);
    }

    /** Same as the 6-argument version; donation = true also counts the expense as a donation from the Interest Fund. */
    public Transaction recordExpenseTransaction(Long userId, LocalDate date, BigDecimal amount,
                                                Long fromAccountId, Long categoryId, String note, boolean donation) {
        Transaction tx = recordExpenseTransaction(userId, date, amount, fromAccountId, categoryId, null, note);
        if (donation) {
            tx.setDonation(true);
            tx = transactionRepository.save(tx);
        }
        return tx;
    }

    public Transaction recordExpenseTransaction(Long userId, LocalDate date, BigDecimal amount,
                                                Long fromAccountId, Long categoryId, Long transferTypeId, String note) {
        requirePositiveAmount(amount);
        Account fromAccount = accountRepository.findById(fromAccountId)
                .orElseThrow(() -> new IllegalArgumentException("From account not found"));
        if (!fromAccount.getUserId().equals(userId)) throw new IllegalArgumentException("Account does not belong to user");
        accountService.requireOpen(fromAccount);
        if (fromAccount.getBalance().compareTo(amount) < 0) {
            throw new IllegalArgumentException("Insufficient balance in '" + fromAccount.getName() + "' (available: \u09f3 "
                    + fromAccount.getBalance().toPlainString() + ")");
        }

        BigDecimal before = fromAccount.getBalance();
        fromAccount.setBalance(before.subtract(amount));
        accountRepository.save(fromAccount);

        Transaction tx = transactionRepository.save(Transaction.builder()
                .userId(userId).date(date).type(Transaction.TransactionType.EXPENSE)
                .amount(amount).fromAccountId(fromAccountId).categoryId(categoryId)
                .transferTypeId(transferTypeId).note(note).build());

        accountService.logBalanceChange(fromAccountId, userId, before, fromAccount.getBalance(),
                AccountLog.ChangeType.DEBIT, AccountLog.ReferenceType.EXPENSE, tx.getId(), note);
        return tx;
    }

    public Transaction recordTransferTransaction(Long userId, LocalDate date, BigDecimal amount,
                                                 Long fromAccountId, Long toAccountId, Long transferTypeId, String note) {
        requirePositiveAmount(amount);
        Account fromAccount = accountRepository.findById(fromAccountId)
                .orElseThrow(() -> new IllegalArgumentException("From account not found"));
        Account toAccount = accountRepository.findById(toAccountId)
                .orElseThrow(() -> new IllegalArgumentException("To account not found"));

        if (!fromAccount.getUserId().equals(userId) || !toAccount.getUserId().equals(userId))
            throw new IllegalArgumentException("Accounts do not belong to user");
        accountService.requireOpen(fromAccount);
        accountService.requireOpen(toAccount);
        if (fromAccount.getId().equals(toAccount.getId()))
            throw new IllegalArgumentException("Cannot transfer to the same account");
        if (fromAccount.getBalance().compareTo(amount) < 0) {
            throw new IllegalArgumentException("Insufficient balance in '" + fromAccount.getName() + "' (available: \u09f3 "
                    + fromAccount.getBalance().toPlainString() + ")");
        }

        BigDecimal fromBefore = fromAccount.getBalance();
        BigDecimal toBefore = toAccount.getBalance();

        fromAccount.setBalance(fromBefore.subtract(amount));
        toAccount.setBalance(toBefore.add(amount));
        accountRepository.save(fromAccount);
        accountRepository.save(toAccount);

        Transaction tx = transactionRepository.save(Transaction.builder()
                .userId(userId).date(date).type(Transaction.TransactionType.TRANSFER)
                .amount(amount).fromAccountId(fromAccountId).toAccountId(toAccountId)
                .transferTypeId(transferTypeId).note(note).build());

        accountService.logBalanceChange(fromAccountId, userId, fromBefore, fromAccount.getBalance(),
                AccountLog.ChangeType.DEBIT, AccountLog.ReferenceType.TRANSFER, tx.getId(), note);
        accountService.logBalanceChange(toAccountId, userId, toBefore, toAccount.getBalance(),
                AccountLog.ChangeType.CREDIT, AccountLog.ReferenceType.TRANSFER, tx.getId(), note);
        return tx;
    }

    public Transaction updateTransaction(Long transactionId, Long userId, LocalDate date,
                                         BigDecimal newAmount, Long categoryId, Long transferTypeId, String note) {
        requirePositiveAmount(newAmount);
        Transaction tx = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new IllegalArgumentException("Transaction not found"));
        if (!tx.getUserId().equals(userId)) throw new IllegalArgumentException("Access denied");
        loanRepository.findByInitialTransactionId(transactionId).ifPresent(loan -> {
            throw new IllegalArgumentException("This transaction was created by a loan (" + loan.getPersonName()
                    + "). Edit or delete it from the Loans tab instead, so the loan record stays in sync.");
        });

        if (tx.getLoanId() != null) {
            loanRepository.findById(tx.getLoanId()).ifPresent(loan -> {
                BigDecimal newTotalRepaid = transactionRepository.sumAmountByLoanId(loan.getId())
                        .subtract(tx.getAmount()).add(newAmount);
                if (newTotalRepaid.compareTo(loan.getPrincipalAmount()) > 0) {
                    throw new IllegalArgumentException("Total repaid (৳ " + newTotalRepaid.toPlainString()
                            + ") would exceed the loan amount (৳ " + loan.getPrincipalAmount().toPlainString() + ")");
                }
            });
        }

        requireAccountsOpen(tx);
        BigDecimal diff = newAmount.subtract(tx.getAmount());

        if (tx.getType() == Transaction.TransactionType.INCOME) {
            Account acc = accountRepository.findById(tx.getToAccountId()).orElseThrow();
            BigDecimal before = acc.getBalance();
            requireNotNegative(acc, before.add(diff));
            acc.setBalance(before.add(diff));
            accountRepository.save(acc);
            accountService.logBalanceChange(acc.getId(), userId, before, acc.getBalance(),
                    AccountLog.ChangeType.ADJUSTMENT, AccountLog.ReferenceType.INCOME, transactionId, note);
        } else if (tx.getType() == Transaction.TransactionType.EXPENSE) {
            Account acc = accountRepository.findById(tx.getFromAccountId()).orElseThrow();
            BigDecimal before = acc.getBalance();
            BigDecimal after = before.subtract(diff);
            if (after.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Insufficient balance in '" + acc.getName() + "' (available: \u09f3 "
                        + before.toPlainString() + ")");
            }
            acc.setBalance(after);
            accountRepository.save(acc);
            accountService.logBalanceChange(acc.getId(), userId, before, acc.getBalance(),
                    AccountLog.ChangeType.ADJUSTMENT, AccountLog.ReferenceType.EXPENSE, transactionId, note);
        } else if (tx.getType() == Transaction.TransactionType.TRANSFER) {
            Account from = accountRepository.findById(tx.getFromAccountId()).orElseThrow();
            Account to = accountRepository.findById(tx.getToAccountId()).orElseThrow();
            BigDecimal fromBefore = from.getBalance();
            BigDecimal toBefore = to.getBalance();
            BigDecimal fromAfter = fromBefore.subtract(diff);
            if (fromAfter.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Insufficient balance in '" + from.getName() + "' (available: \u09f3 "
                        + fromBefore.toPlainString() + ")");
            }
            requireNotNegative(to, toBefore.add(diff));
            from.setBalance(fromAfter);
            to.setBalance(toBefore.add(diff));
            accountRepository.save(from);
            accountRepository.save(to);
            accountService.logBalanceChange(from.getId(), userId, fromBefore, from.getBalance(),
                    AccountLog.ChangeType.ADJUSTMENT, AccountLog.ReferenceType.TRANSFER, transactionId, note);
            accountService.logBalanceChange(to.getId(), userId, toBefore, to.getBalance(),
                    AccountLog.ChangeType.ADJUSTMENT, AccountLog.ReferenceType.TRANSFER, transactionId, note);
        }

        tx.setDate(date);
        tx.setAmount(newAmount);
        tx.setCategoryId(categoryId);
        tx.setTransferTypeId(transferTypeId);
        tx.setNote(note);
        Transaction saved = transactionRepository.save(tx);
        syncLoanStatus(saved.getLoanId());
        return saved;
    }

    public void deleteTransaction(Long transactionId, Long userId) {
        Transaction tx = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new IllegalArgumentException("Transaction not found"));
        if (!tx.getUserId().equals(userId)) throw new IllegalArgumentException("Access denied");
        loanRepository.findByInitialTransactionId(transactionId).ifPresent(loan -> {
            throw new IllegalArgumentException("This transaction was created by a loan (" + loan.getPersonName()
                    + "). Delete it from the Loans tab instead, so the loan record is removed too instead of being left behind.");
        });

        requireAccountsOpen(tx);
        if (tx.getType() == Transaction.TransactionType.INCOME && tx.getToAccountId() != null) {
            accountRepository.findById(tx.getToAccountId()).ifPresent(acc -> {
                BigDecimal before = acc.getBalance();
                requireNotNegative(acc, before.subtract(tx.getAmount()));
                acc.setBalance(before.subtract(tx.getAmount()));
                accountRepository.save(acc);
                accountService.logBalanceChange(acc.getId(), userId, before, acc.getBalance(),
                        AccountLog.ChangeType.DEBIT, AccountLog.ReferenceType.INCOME, transactionId, "Transaction deleted");
            });
        } else if (tx.getType() == Transaction.TransactionType.EXPENSE && tx.getFromAccountId() != null) {
            accountRepository.findById(tx.getFromAccountId()).ifPresent(acc -> {
                BigDecimal before = acc.getBalance();
                acc.setBalance(before.add(tx.getAmount()));
                accountRepository.save(acc);
                accountService.logBalanceChange(acc.getId(), userId, before, acc.getBalance(),
                        AccountLog.ChangeType.CREDIT, AccountLog.ReferenceType.EXPENSE, transactionId, "Transaction deleted");
            });
        } else if (tx.getType() == Transaction.TransactionType.TRANSFER) {
            if (tx.getFromAccountId() != null) accountRepository.findById(tx.getFromAccountId()).ifPresent(acc -> {
                BigDecimal before = acc.getBalance();
                acc.setBalance(before.add(tx.getAmount()));
                accountRepository.save(acc);
                accountService.logBalanceChange(acc.getId(), userId, before, acc.getBalance(),
                        AccountLog.ChangeType.CREDIT, AccountLog.ReferenceType.TRANSFER, transactionId, "Transaction deleted");
            });
            if (tx.getToAccountId() != null) accountRepository.findById(tx.getToAccountId()).ifPresent(acc -> {
                BigDecimal before = acc.getBalance();
                requireNotNegative(acc, before.subtract(tx.getAmount()));
                acc.setBalance(before.subtract(tx.getAmount()));
                accountRepository.save(acc);
                accountService.logBalanceChange(acc.getId(), userId, before, acc.getBalance(),
                        AccountLog.ChangeType.DEBIT, AccountLog.ReferenceType.TRANSFER, transactionId, "Transaction deleted");
            });
        }
        Long linkedLoanId = tx.getLoanId();
        transactionRepository.deleteById(transactionId);
        syncLoanStatus(linkedLoanId);
    }

    /** A transaction that touches a closed (matured) account cannot be edited or deleted. */
    private void requireAccountsOpen(Transaction tx) {
        if (tx.getFromAccountId() != null) accountRepository.findById(tx.getFromAccountId()).ifPresent(accountService::requireOpen);
        if (tx.getToAccountId() != null) accountRepository.findById(tx.getToAccountId()).ifPresent(accountService::requireOpen);
    }

    /**
     * Matures an account: moves its whole balance to the target account as a TRANSFER, adds the interest to the
     * target as an INCOME, then closes the account (balance 0). Allowed before the maturity date too.
     */
    public void matureAccount(Long userId, Long accountId, Long targetAccountId, BigDecimal interest, Long interestCategoryId) {
        if (interest == null || interest.compareTo(BigDecimal.ZERO) < 0)
            throw new IllegalArgumentException("Interest cannot be negative");
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found"));
        if (!account.getUserId().equals(userId)) throw new IllegalArgumentException("Access denied");
        accountService.requireOpen(account);
        if (!Boolean.TRUE.equals(account.getAccountType().getHasMaturity()))
            throw new IllegalArgumentException("Only an account whose type has maturity can be matured");
        if (targetAccountId == null) throw new IllegalArgumentException("Select an account");
        if (targetAccountId.equals(accountId)) throw new IllegalArgumentException("Cannot mature into the same account");

        LocalDate today = LocalDate.now();
        BigDecimal principal = account.getBalance();
        String name = account.getName();
        if (principal.compareTo(BigDecimal.ZERO) > 0) {
            recordTransferTransaction(userId, today, principal, accountId, targetAccountId, null,
                    "Maturity principal - " + name);
        }
        if (interest.compareTo(BigDecimal.ZERO) > 0) {
            recordIncomeTransaction(userId, today, interest, targetAccountId, interestCategoryId,
                    "Maturity interest - " + name, true);
        }
        Account fresh = accountRepository.findById(accountId).orElseThrow();
        fresh.setClosed(true);
        accountRepository.save(fresh);
    }

    private void requirePositiveAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
    }

    private void requireNotNegative(Account account, BigDecimal balanceAfter) {
        if (balanceAfter.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Insufficient balance in '" + account.getName() + "' (available: ৳ "
                    + account.getBalance().toPlainString() + ")");
        }
    }

    /** Re-syncs a loan's OPEN/SETTLED status after a repayment is edited or deleted from the Transaction tab. */
    private void syncLoanStatus(Long loanId) {
        if (loanId == null) return;
        loanRepository.findById(loanId).ifPresent(loan -> {
            BigDecimal remaining = loan.getPrincipalAmount().subtract(transactionRepository.sumAmountByLoanId(loanId));
            Loan.LoanStatus correctStatus = remaining.compareTo(BigDecimal.ZERO) <= 0
                    ? Loan.LoanStatus.SETTLED : Loan.LoanStatus.OPEN;
            if (loan.getStatus() != correctStatus) {
                loan.setStatus(correctStatus);
                loanRepository.save(loan);
            }
        });
    }

    /**
     * Interest Fund totals. Only transactions from the opening start date on are counted; the opening amount is added.
     * Remaining never goes below 0; what was given beyond the fund shows as extraGiven. openingStart is null when no
     * opening balance is set (then everything is counted and opening is 0).
     */
    public record InterestFundSummary(BigDecimal opening, LocalDate openingStart, BigDecimal totalInterest,
                                      BigDecimal totalDonated, BigDecimal remaining, BigDecimal extraGiven) {}

    /** The day the fund starts counting; far in the past when no opening balance is set. */
    private static final LocalDate NO_START = LocalDate.of(1900, 1, 1);

    private LocalDate fundStart(Long userId) {
        return openingRepository.findByUserId(userId).map(InterestFundOpening::getStartDate).orElse(NO_START);
    }

    private BigDecimal fundOpening(Long userId) {
        return openingRepository.findByUserId(userId).map(InterestFundOpening::getAmount).orElse(BigDecimal.ZERO);
    }

    public Optional<InterestFundOpening> getInterestFundOpening(Long userId) {
        return openingRepository.findByUserId(userId);
    }

    /** Sets or changes the opening balance: what was left to donate before the start date (minus when more was given than the interest), and the start date. */
    public InterestFundOpening setInterestFundOpening(Long userId, BigDecimal amount, LocalDate startDate) {
        if (amount == null) throw new IllegalArgumentException("Enter the opening balance");
        if (startDate == null) throw new IllegalArgumentException("Select the start date");
        InterestFundOpening o = openingRepository.findByUserId(userId)
                .orElseGet(() -> InterestFundOpening.builder().userId(userId).build());
        o.setAmount(amount);
        o.setStartDate(startDate);
        return openingRepository.save(o);
    }

    public InterestFundSummary getInterestFundSummary(Long userId) {
        Optional<InterestFundOpening> o = openingRepository.findByUserId(userId);
        LocalDate from = o.map(InterestFundOpening::getStartDate).orElse(NO_START);
        BigDecimal opening = o.map(InterestFundOpening::getAmount).orElse(BigDecimal.ZERO);
        BigDecimal interest = transactionRepository.sumInterest(userId, from);
        BigDecimal donated = transactionRepository.sumDonation(userId, from);
        BigDecimal diff = opening.add(interest).subtract(donated);
        return new InterestFundSummary(opening, o.map(InterestFundOpening::getStartDate).orElse(null), interest, donated,
                diff.max(BigDecimal.ZERO), diff.negate().max(BigDecimal.ZERO));
    }

    /**
     * How much a donation of this amount goes beyond what is left in the fund (0 when it fits). Used for the
     * warning only, it never blocks. When editing a donation pass its id so its old amount is not counted twice.
     */
    public BigDecimal getDonationOverLimit(Long userId, BigDecimal amount, Long excludeTransactionId) {
        LocalDate from = fundStart(userId);
        BigDecimal donated = transactionRepository.sumDonation(userId, from);
        if (excludeTransactionId != null) {
            Transaction old = transactionRepository.findById(excludeTransactionId).orElse(null);
            if (old != null && old.isDonation() && !old.getDate().isBefore(from)) donated = donated.subtract(old.getAmount());
        }
        BigDecimal available = fundOpening(userId).add(transactionRepository.sumInterest(userId, from))
                .subtract(donated).max(BigDecimal.ZERO);
        return amount.subtract(available).max(BigDecimal.ZERO);
    }

    /** Flags or unflags an INCOME as interest. The transaction and the balances are not touched. */
    public Transaction setInterestFlag(Long transactionId, Long userId, boolean interest) {
        Transaction tx = requireFundTransaction(transactionId, userId);
        if (interest && tx.getType() != Transaction.TransactionType.INCOME)
            throw new IllegalArgumentException("Only an income can be counted as interest");
        if (interest) requireNotLoan(tx);
        tx.setInterest(interest);
        return transactionRepository.save(tx);
    }

    /** Flags or unflags an EXPENSE as a donation from the fund. The transaction and the balances are not touched. */
    public Transaction setDonationFlag(Long transactionId, Long userId, boolean donation) {
        Transaction tx = requireFundTransaction(transactionId, userId);
        if (donation && tx.getType() != Transaction.TransactionType.EXPENSE)
            throw new IllegalArgumentException("Only an expense can be counted as a donation");
        if (donation) requireNotLoan(tx);
        tx.setDonation(donation);
        return transactionRepository.save(tx);
    }

    public List<Transaction> getInterestTransactions(Long userId) {
        return transactionRepository.findByUserIdAndInterestTrueAndDateGreaterThanEqualOrderByDateDescIdDesc(userId, fundStart(userId));
    }

    public List<Transaction> getDonationTransactions(Long userId) {
        return transactionRepository.findByUserIdAndDonationTrueAndDateGreaterThanEqualOrderByDateDescIdDesc(userId, fundStart(userId));
    }

    /** Old INCOME (or EXPENSE) transactions not yet flagged, for "Add from old transactions". Loan money and anything before the opening start date is left out. */
    public List<Transaction> getUnflaggedForFund(Long userId, Transaction.TransactionType type) {
        List<Transaction> result = new ArrayList<>();
        LocalDate from = fundStart(userId);
        for (Transaction t : transactionRepository.findByUserIdAndTypeOrderByDateDescIdDesc(userId, type)) {
            boolean flagged = type == Transaction.TransactionType.INCOME ? t.isInterest() : t.isDonation();
            if (!flagged && !t.getDate().isBefore(from) && t.getLoanId() == null
                    && loanRepository.findByInitialTransactionId(t.getId()).isEmpty()) result.add(t);
        }
        return result;
    }

    private Transaction requireFundTransaction(Long transactionId, Long userId) {
        Transaction tx = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new IllegalArgumentException("Transaction not found"));
        if (!tx.getUserId().equals(userId)) throw new IllegalArgumentException("Access denied");
        return tx;
    }

    private void requireNotLoan(Transaction tx) {
        if (tx.getLoanId() != null || loanRepository.findByInitialTransactionId(tx.getId()).isPresent())
            throw new IllegalArgumentException("A loan transaction cannot be counted in the Interest Fund");
    }

    /** Links a transaction (e.g. a repayment) to a loan. */
    public void linkTransactionToLoan(Long transactionId, Long loanId) {
        Transaction tx = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new IllegalArgumentException("Transaction not found"));
        tx.setLoanId(loanId);
        transactionRepository.save(tx);
    }

    public BigDecimal getLoanRepaidAmount(Long loanId) {
        return transactionRepository.sumAmountByLoanId(loanId);
    }

    public List<Transaction> getTransactionsByLoanId(Long loanId) {
        return transactionRepository.findByLoanId(loanId);
    }

    public List<Transaction> getTransactionsByUserId(Long userId) {
        return transactionRepository.findByUserIdOrderByDateDesc(userId);
    }

    public Page<Transaction> getTransactionsPage(Long userId, List<Transaction.TransactionType> types,
                                                  Long categoryId, LocalDate startDate, LocalDate endDate, Long accountId,
                                                  Transaction.TransactionType filterType, Pageable pageable) {
        return transactionRepository.findTransactionsPage(userId, types, categoryId, startDate, endDate, accountId, filterType, pageable);
    }

    /** One page of the distinct dates (newest first) that have a matching transaction; the day-wise Transaction table pages by day. */
    public Page<LocalDate> getTransactionDatesPage(Long userId, List<Transaction.TransactionType> types,
                                                    Long categoryId, LocalDate startDate, LocalDate endDate, Long accountId,
                                                    Transaction.TransactionType filterType, Pageable pageable) {
        return transactionRepository.findTransactionDatesPage(userId, types, categoryId, startDate, endDate, accountId, filterType, pageable);
    }

    public Page<Transaction> getTransfersPage(Long userId, Long transferTypeId, LocalDate startDate, LocalDate endDate, Long accountId, Pageable pageable) {
        return transactionRepository.findTransfersPage(userId, Transaction.TransactionType.TRANSFER, transferTypeId, startDate, endDate, accountId, pageable);
    }

    public List<Transaction> getTransactionsByDateRange(Long userId, LocalDate startDate, LocalDate endDate) {
        return transactionRepository.findByUserIdAndDateBetween(userId, startDate, endDate);
    }

    public BigDecimal getExpenseByCategoryForAccounts(Long userId, Long categoryId, List<Long> accountIds, LocalDate startDate, LocalDate endDate) {
        if (accountIds == null || accountIds.isEmpty()) return BigDecimal.ZERO;
        return transactionRepository.sumExpenseByCategoryAndFromAccountIds(userId, Transaction.TransactionType.EXPENSE, categoryId, accountIds, startDate, endDate);
    }

    public BigDecimal getExpenseByAccountIds(Long userId, List<Long> accountIds, LocalDate startDate, LocalDate endDate) {
        if (accountIds == null || accountIds.isEmpty()) return BigDecimal.ZERO;
        return transactionRepository.sumExpenseByFromAccountIdsAndDateRange(userId, Transaction.TransactionType.EXPENSE, accountIds, startDate, endDate);
    }

    public LocalDate getEarliestTransactionDate(Long userId) {
        return transactionRepository.findEarliestDateByUserId(userId);
    }

    public BigDecimal getIncomeByAccountIds(Long userId, List<Long> accountIds, LocalDate startDate, LocalDate endDate) {
        if (accountIds == null || accountIds.isEmpty()) return BigDecimal.ZERO;
        return transactionRepository.sumIncomeByToAccountIdsAndDateRange(userId, Transaction.TransactionType.INCOME, accountIds, startDate, endDate);
    }

    /** Expense for an account type in a date range. Transfers between own accounts are not counted. */
    public BigDecimal getEffectiveExpense(Long userId, List<Account> accounts, String typeName, LocalDate start, LocalDate end) {
        List<Long> accountIds = new ArrayList<>();
        for (Account a : accounts) {
            if (typeName.equalsIgnoreCase(a.getAccountType().getName())) accountIds.add(a.getId());
        }
        return getExpenseByAccountIds(userId, accountIds, start, end);
    }

    /** Reports tab: income into the given accounts, optionally limited to one category (null = any). */
    public BigDecimal getIncomeFiltered(Long userId, List<Long> accountIds, Long categoryId, LocalDate start, LocalDate end) {
        if (accountIds == null || accountIds.isEmpty()) return BigDecimal.ZERO;
        return transactionRepository.sumIncomeFiltered(userId, Transaction.TransactionType.INCOME, accountIds, categoryId, start, end);
    }

    /** Reports tab: expense from the given accounts, optionally limited to one category (null = any). */
    public BigDecimal getExpenseFiltered(Long userId, List<Long> accountIds, Long categoryId, LocalDate start, LocalDate end) {
        if (accountIds == null || accountIds.isEmpty()) return BigDecimal.ZERO;
        return transactionRepository.sumExpenseFiltered(userId, Transaction.TransactionType.EXPENSE, accountIds, categoryId, start, end);
    }

    /** Transaction id -> date, for Account Log rows. */
    public Map<Long, LocalDate> getDatesByIds(Collection<Long> ids) {
        Map<Long, LocalDate> dates = new HashMap<>();
        if (ids == null || ids.isEmpty()) return dates;
        for (Transaction t : transactionRepository.findAllById(ids)) dates.put(t.getId(), t.getDate());
        return dates;
    }
}