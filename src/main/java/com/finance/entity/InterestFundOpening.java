package com.finance.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import javax.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Interest Fund opening balance, like the initial balance of an account: what was left to donate before the start
 * date. Only transactions from the start date on are counted by the fund. One row per user.
 */
@Entity
@Table(name = "interest_fund_opening")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterestFundOpening {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;
}
