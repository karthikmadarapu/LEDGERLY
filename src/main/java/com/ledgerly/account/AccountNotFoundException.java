package com.ledgerly.account;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Thrown when an account id doesn't exist. Spring turns it into HTTP 404 with the reason in the body. */
public class AccountNotFoundException extends ResponseStatusException {

	public AccountNotFoundException(UUID id) {
		super(HttpStatus.NOT_FOUND, "Account not found: " + id);
	}
}
