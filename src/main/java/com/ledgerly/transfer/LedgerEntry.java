package com.ledgerly.transfer;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One row of "ledger_entries" (V3): one side of a transfer.
 * Negative amount = money left the account (debit), positive = money arrived (credit).
 * Entries are never updated or deleted; a mistake is fixed with a new reversing transfer.
 */
@Entity
@Immutable
@Table(name = "ledger_entries")
public class LedgerEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "account_id", nullable = false)
	private UUID accountId;

	@Column(name = "transfer_id", nullable = false)
	private UUID transferId;

	/** Signed, in cents. Never 0. */
	@Column(nullable = false)
	private long amount;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected LedgerEntry() {
	}

	private LedgerEntry(UUID accountId, UUID transferId, long amount) {
		this.accountId = accountId;
		this.transferId = transferId;
		this.amount = amount;
		this.createdAt = Instant.now();
	}

	/** Money leaving an account: stored as a negative amount. */
	public static LedgerEntry debit(UUID accountId, UUID transferId, long amount) {
		return new LedgerEntry(accountId, transferId, Math.negateExact(amount));
	}

	/** Money arriving in an account: stored as a positive amount. */
	public static LedgerEntry credit(UUID accountId, UUID transferId, long amount) {
		return new LedgerEntry(accountId, transferId, amount);
	}

	public UUID getId() {
		return id;
	}

	public UUID getAccountId() {
		return accountId;
	}

	public UUID getTransferId() {
		return transferId;
	}

	public long getAmount() {
		return amount;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
