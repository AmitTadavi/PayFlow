package com.payflow.repository;

import com.payflow.entity.AccountType;
import com.payflow.entity.Wallet;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    Optional<Wallet> findByOwnerId(Long ownerId);

    Optional<Wallet> findByWalletCode(String walletCode);

    @Query("SELECT w.id FROM Wallet w WHERE w.owner.id = :ownerId")
    Optional<Long> findIdByOwnerId(@Param("ownerId") Long ownerId);

    @Query("SELECT w.id FROM Wallet w WHERE w.walletCode = :walletCode")
    Optional<Long> findIdByWalletCode(@Param("walletCode") String walletCode);

    @Query("SELECT w.id FROM Wallet w WHERE w.walletCode = :walletCode AND w.accountType = :accountType")
    Optional<Long> findIdByWalletCodeAndAccountType(
            @Param("walletCode") String walletCode,
            @Param("accountType") AccountType accountType
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM Wallet w WHERE w.id = :id")
    Optional<Wallet> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT COALESCE(SUM(w.balance), 0) FROM Wallet w")
    BigDecimal sumAllBalances();
}
