package com.ledgerly.idempotency;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.ledgerly.account.AccountService;
import com.ledgerly.transfer.Transfer;
import com.ledgerly.transfer.TransferCommand;
import com.ledgerly.transfer.TransferRepository;
import com.ledgerly.transfer.TransferService;
import com.ledgerly.user.LedgerlyUser;

/**
 * Item 8: run a transfer at most once per Idempotency-Key (per user, since V5).
 *
 * FIRST:  is the caller the OWNER of the sending account? If not: 403, and nothing else happens.
 * THEN ONE transaction:  look up key -> (not found) -> transfer + debit + credit -> INSERT key -> COMMIT
 *
 * The UNIQUE key in the database is the real guard. If two identical requests race,
 * both may see "not found", but only one INSERT of the key can succeed. The loser's
 * transaction rolls back completely (its transfer and entries disappear too), and we
 * answer it with the winner's transfer.
 */
@Service
public class IdempotentTransferService {

	/** What happened: the transfer, and whether it was created now or replayed from earlier. */
	public record Result(Transfer transfer, boolean replayed) {
	}

	private final IdempotencyKeyRepository keys;
	private final TransferService transferService;
	private final TransferRepository transfers;
	private final AccountService accounts;
	private final TransactionTemplate tx;

	public IdempotentTransferService(IdempotencyKeyRepository keys, TransferService transferService,
			TransferRepository transfers, AccountService accounts, TransactionTemplate tx) {
		this.keys = keys;
		this.transferService = transferService;
		this.transfers = transfers;
		this.accounts = accounts;
		this.tx = tx;
	}

	/*
	 * Why TransactionTemplate here instead of @Transactional:
	 * we need to catch the duplicate-key failure AFTER its transaction has rolled back,
	 * and then look the key up again in a NEW transaction. @Transactional wraps the
	 * whole method, so it can't do "try one transaction, then start another".
	 * TransactionTemplate is the same thing as @Transactional, written as code.
	 */
	public Result transfer(LedgerlyUser me, String key, TransferCommand cmd) {
		// ① Authorization first: only the owner may send from an account (ADMIN too).
		// A refused request never reaches the idempotency table or the ledger.
		// Safe before the lock: an account's owner can never change.
		accounts.requireOwner(me, cmd.fromAccountId());

		IdempotencyKey.Id id = new IdempotencyKey.Id(me.id(), key);
		String hash = cmd.requestHash();
		try {
			return tx.execute(status -> {
				var existing = keys.findById(id);
				if (existing.isPresent()) {
					return replay(existing.get(), key, hash); // retry of a request we already did
				}
				Transfer transfer = transferService.transfer(cmd);                        // joins THIS transaction
				keys.saveAndFlush(new IdempotencyKey(me.id(), key, hash, transfer.getId())); // fails if key exists
				return new Result(transfer, false);
			});
		}
		catch (DataIntegrityViolationException lostTheRace) {
			// Another request with the same key committed first. Ours was rolled back entirely.
			return tx.execute(status -> keys.findById(id)
					.map(winner -> replay(winner, key, hash))
					.orElseThrow(() -> lostTheRace)); // not a key clash after all: rethrow
		}
	}

	private Result replay(IdempotencyKey saved, String key, String hash) {
		if (!saved.getRequestHash().equals(hash)) {
			throw new IdempotencyKeyReusedException(key);
		}
		Transfer original = transfers.findById(saved.getTransferId()).orElseThrow();
		return new Result(original, true);
	}
}
