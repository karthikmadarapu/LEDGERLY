package com.ledgerly.account;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring writes the implementation for us: save(), findById(), existsById(), ...
 */
public interface AccountRepository extends JpaRepository<Account, UUID> {

	/**
	 * Balance = sum of this account's ledger entries (negative = money out, positive = money in).
	 * COALESCE turns "no entries yet" (SUM = NULL) into 0.
	 */
	@Query(value = "SELECT COALESCE(SUM(amount), 0) FROM ledger_entries WHERE account_id = :accountId",
			nativeQuery = true)
	long balanceOf(@Param("accountId") UUID accountId);
}
