package com.ledgerly.account;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ledgerly.user.LedgerlyUser;

/**
 * The business logic for accounts. Controllers call this; this calls the repository.
 *
 * Every method that reads or uses an account takes the logged-in user (LedgerlyUser),
 * so "who is asking" is always part of the decision.
 */
@Service
public class AccountService {

	private final AccountRepository accounts;

	public AccountService(AccountRepository accounts) {
		this.accounts = accounts;
	}

	/** The owner is whoever is logged in. It never comes from the request body. */
	@Transactional
	public Account create(LedgerlyUser me, String name, String currency) {
		return accounts.save(new Account(name, currency, me.id()));
	}

	/** Owner or ADMIN can read it. Anyone else: 403. Unknown id: 404. */
	@Transactional(readOnly = true)
	public Account getVisibleTo(LedgerlyUser me, UUID id) {
		Account account = find(id);
		if (!me.isAdmin() && !account.isOwnedBy(me.id())) {
			throw new AccountAccessDeniedException(id);
		}
		return account;
	}

	/** My accounts, or every account for an ADMIN. */
	@Transactional(readOnly = true)
	public List<Account> listVisibleTo(LedgerlyUser me) {
		return me.isAdmin()
				? accounts.findAll(Sort.by("createdAt"))
				: accounts.findByOwnerIdOrderByCreatedAtAsc(me.id());
	}

	/**
	 * Only the OWNER may send money from an account. No exception for ADMIN:
	 * moving a customer's money will be a separate, audited action (reversals).
	 */
	@Transactional(readOnly = true)
	public void requireOwner(LedgerlyUser me, UUID accountId) {
		if (!find(accountId).isOwnedBy(me.id())) {
			throw new AccountAccessDeniedException(accountId);
		}
	}

	/** Balance in the smallest unit (cents). Call getVisibleTo first: this does no access check. */
	@Transactional(readOnly = true)
	public long balanceOf(Account account) {
		return accounts.balanceOf(account.getId());
	}

	private Account find(UUID id) {
		return accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id));
	}
}
