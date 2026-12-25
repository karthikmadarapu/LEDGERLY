package com.ledgerly.transfer;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ledgerly.account.Account;
import com.ledgerly.account.AccountNotFoundException;
import com.ledgerly.account.AccountRepository;

/**
 * Item 7: a transfer = one transfer row + one debit + one credit, saved in ONE transaction.
 *
 * If anything fails half-way (crash, constraint, exception), the whole transaction rolls back:
 * no transfer, no debit, no credit. Money can never vanish or appear.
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
		Account from = findAccount(cmd.fromAccountId());
		Account to = findAccount(cmd.toAccountId());
		if (!from.getCurrency().equals(cmd.currency()) || !to.getCurrency().equals(cmd.currency())) {
			throw new TransferRejectedException("Transfer currency " + cmd.currency()
					+ " must match both accounts (" + from.getCurrency() + ", " + to.getCurrency() + ")");
		}

		// 1. The event: "from paid to, amount".
		Transfer transfer = transfers.save(new Transfer(from.getId(), to.getId(), cmd.amount(), cmd.currency()));

		// 2. The accounting: two entries that add up to 0.
		entries.save(LedgerEntry.debit(from.getId(), transfer.getId(), cmd.amount()));   // -amount
		entries.save(LedgerEntry.credit(to.getId(), transfer.getId(), cmd.amount()));    // +amount

		return transfer;
	}

	@Transactional(readOnly = true)
	public Transfer get(UUID id) {
		return transfers.findById(id).orElseThrow(() -> new TransferNotFoundException(id));
	}

	private Account findAccount(UUID id) {
		return accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id));
	}
}
