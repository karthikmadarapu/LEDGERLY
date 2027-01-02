package com.ledgerly.transfer;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ledgerly.account.Account;
import com.ledgerly.account.AccountNotFoundException;
import com.ledgerly.account.AccountRepository;
import com.ledgerly.user.LedgerlyUser;

/**
 * Item 7: a transfer = one transfer row + one debit + one credit, saved in ONE transaction.
 *
 * If anything fails half-way (crash, constraint, exception), the whole transaction rolls back:
 * no transfer, no debit, no credit. Money can never vanish or appear.
 *
 * Week 2: lock both accounts (in a fixed order) BEFORE checking the balance,
 * so two transfers can't both spend the same money, and can't deadlock.
 *
 * This is the money engine: transfer() checks the LEDGER rules only. Whether the caller is
 * ALLOWED to send from the account is checked before this, in IdempotentTransferService.
 */
@Service
public class TransferService {

	private final AccountRepository accounts;
	private final TransferRepository transfers;
	private final LedgerEntryRepository entries;

	public TransferService(AccountRepository accounts, TransferRepository transfers, LedgerEntryRepository entries) {
		this.accounts = accounts;
		this.transfers = transfers;
		this.entries = entries;
	}

	/**
	 * Called on its own, this starts a new transaction.
	 * Called from inside another transaction (item 8), it JOINS that one,
	 * so the idempotency key is saved in the same all-or-nothing unit.
	 */
	@Transactional
	public Transfer transfer(TransferCommand cmd) {
		if (cmd.fromAccountId().equals(cmd.toAccountId())) {
			throw new TransferRejectedException("Cannot transfer to the same account");
		}

		// STEP 1 - LOCK both account rows, always smaller id first (prevents deadlock).
		// From here until COMMIT/ROLLBACK, no other transfer can touch these two accounts.
		lockBothInOrder(cmd.fromAccountId(), cmd.toAccountId());
		Account from = findAccount(cmd.fromAccountId());
		Account to = findAccount(cmd.toAccountId());

		if (!from.getCurrency().equals(cmd.currency()) || !to.getCurrency().equals(cmd.currency())) {
			throw new TransferRejectedException("Transfer currency " + cmd.currency()
					+ " must match both accounts (" + from.getCurrency() + ", " + to.getCurrency() + ")");
		}

		// STEP 2 - CHECK the balance. Safe now: we hold the lock, so nobody else can
		// add or remove entries for this account until we're done.
		long balance = accounts.balanceOf(from.getId());
		if (balance < cmd.amount()) {
			throw new InsufficientFundsException(from.getId(), balance, cmd.amount());
		}

		// STEP 3 - WRITE.
		// 1. The event: "from paid to, amount".
		Transfer transfer = transfers.save(new Transfer(from.getId(), to.getId(), cmd.amount(), cmd.currency()));

		// 2. The accounting: two entries that add up to 0.
		entries.save(LedgerEntry.debit(from.getId(), transfer.getId(), cmd.amount()));   // -amount
		entries.save(LedgerEntry.credit(to.getId(), transfer.getId(), cmd.amount()));    // +amount

		return transfer;
	}

	/** Visible to ADMIN, or to whoever owns the sending or the receiving account. Anyone else: 403. */
	@Transactional(readOnly = true)
	public Transfer getVisibleTo(LedgerlyUser me, UUID id) {
		Transfer transfer = transfers.findById(id).orElseThrow(() -> new TransferNotFoundException(id));
		if (me.isAdmin() || ownedBy(transfer.getFromAccountId(), me) || ownedBy(transfer.getToAccountId(), me)) {
			return transfer;
		}
		throw new TransferAccessDeniedException(id);
	}

	private boolean ownedBy(UUID accountId, LedgerlyUser me) {
		return accounts.findById(accountId).map(a -> a.isOwnedBy(me.id())).orElse(false);
	}

	/**
	 * Deadlock prevention: every transfer locks the "smaller" id first.
	 * A->B and B->A then both start by locking the same account, so one simply waits
	 * for the other instead of each holding one lock and waiting for the other's.
	 * (Any fixed order works, as long as EVERY transfer uses the same one.)
	 */
	private void lockBothInOrder(UUID x, UUID y) {
		UUID first = x.compareTo(y) < 0 ? x : y;
		UUID second = first.equals(x) ? y : x;
		lock(first);
		lock(second);
	}

	private void lock(UUID id) {
		accounts.findByIdForUpdate(id).orElseThrow(() -> new AccountNotFoundException(id));
	}

	/** Already locked by lockBothInOrder, so this comes from Hibernate's cache, no extra query. */
	private Account findAccount(UUID id) {
		return accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id));
	}
}
