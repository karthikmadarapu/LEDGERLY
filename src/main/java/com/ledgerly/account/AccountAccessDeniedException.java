package com.ledgerly.account;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * The caller is logged in, but this account isn't theirs. HTTP 403 Forbidden.
 * (401 = "I don't know who you are". 403 = "I know who you are, and the answer is no".)
 */
public class AccountAccessDeniedException extends ResponseStatusException {

	public AccountAccessDeniedException(UUID accountId) {
		super(HttpStatus.FORBIDDEN, "You don't have access to account " + accountId);
	}
}
