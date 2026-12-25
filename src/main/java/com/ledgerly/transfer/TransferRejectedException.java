package com.ledgerly.transfer;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * The request was well-formed but breaks a business rule
 * (same account on both sides, currency doesn't match the accounts). HTTP 422.
 */
public class TransferRejectedException extends ResponseStatusException {

	public TransferRejectedException(String reason) {
		super(HttpStatus.UNPROCESSABLE_CONTENT, reason);
	}
}
