package com.payflow.repository;

import com.payflow.entity.WalletTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

    Optional<WalletTransaction> findByReferenceId(String referenceId);

    @Query("""
            SELECT t FROM WalletTransaction t
            WHERE t.sourceWallet.id = :walletId OR t.destinationWallet.id = :walletId
            ORDER BY t.createdAt DESC, t.id DESC
            """)
    Page<WalletTransaction> findAllByWalletId(@Param("walletId") Long walletId, Pageable pageable);
}
