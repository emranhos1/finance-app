package com.finance.repository;

import com.finance.entity.InterestFundOpening;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InterestFundOpeningRepository extends JpaRepository<InterestFundOpening, Long> {
    Optional<InterestFundOpening> findByUserId(Long userId);
}
