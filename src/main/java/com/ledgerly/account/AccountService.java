package com.ledgerly.account;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The business logic for accounts. Controllers call this; this calls the repository.
 */
@Service
public class AccountService {

	private final AccountRepository accounts;

	public AccountService(AccountRepository accounts) {
		this.accounts = accounts;
	}

	@Transactional
	public Account create(String name, String currency) {
		return accounts.save(new Account(name, currency));
	}

	@Transactional(readOnly = true)
	public Account get(UUID id) {
		return accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id));
	}

	/** Balance in the smallest unit (cents), calculated from ledger entries. */
	@Transactional(readOnly = true)
	public long balance(UUID id) {
		if (!accounts.existsById(id)) {
			throw new AccountNotFoundException(id);
		}
		return accounts.balanceOf(id);
	}
}
