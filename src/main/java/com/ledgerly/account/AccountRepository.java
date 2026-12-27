package com.ledgerly.account;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

/**
 * Spring writes the implementation for us: save(), findById(), existsById(), ...
 */
public interface AccountRepository extends JpaRepository<Account, UUID> {

	/**
	 * Reads the account AND locks its row until the current transaction ends:
	 *   SELECT ... FROM accounts WHERE id = ? FOR NO KEY UPDATE
	 * Any other transaction that tries to lock the same account waits here.
	 * Must be called inside a @Transactional method (the lock lives as long as the transaction).
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT a FROM Account a WHERE a.id = :id")
	Optional<Account> findByIdForUpdate(@Param("id") UUID id);

	/**
	 * Balance = sum of this account's ledger entries (negative = money out, positive = money in).
	 * COALESCE turns "no entries yet" (SUM = NULL) into 0.
	 */
	@Query(value = "SELECT COALESCE(SUM(amount), 0) FROM ledger_entries WHERE account_id = :accountId",
			nativeQuery = true)
	long balanceOf(@Param("accountId") UUID accountId);
}
