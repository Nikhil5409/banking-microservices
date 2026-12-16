package com.nikhil.banking.transaction.transaction;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Optional<Transaction> findByReference(String reference);

    Optional<Transaction> findByInitiatedByAndIdempotencyKey(Long initiatedBy, String idempotencyKey);

    @Query("""
            select t from Transaction t
            where t.fromAccountNumber = :accountNumber or t.toAccountNumber = :accountNumber
            order by t.createdAt desc, t.id desc
            """)
    Page<Transaction> findByAccount(@Param("accountNumber") String accountNumber, Pageable pageable);

    /** Transactions left half-way that haven't been touched for a while: candidates for recovery. */
    List<Transaction> findTop50ByStatusInAndUpdatedAtBeforeOrderByUpdatedAtAsc(
            Collection<TransactionStatus> statuses, LocalDateTime updatedBefore);
}
