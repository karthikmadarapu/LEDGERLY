package com.ledgerly.account;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Thrown when an account id doesn't exist. Spring turns it into HTTP 404. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class AccountNotFoundException extends RuntimeException {

	public AccountNotFoundException(UUID id) {
		super("Account not found: " + id);
	}
}
