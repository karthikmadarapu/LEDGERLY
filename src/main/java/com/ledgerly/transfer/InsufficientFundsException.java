package com.ledgerly.transfer;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The sender's balance (sum of its entries) is lower than the amount. HTTP 422. */
public class InsufficientFundsException extends ResponseStatusException {

	public InsufficientFundsException(UUID accountId, long balance, long requested) {
		super(HttpStatus.UNPROCESSABLE_CONTENT, "Insufficient funds in account " + accountId
				+ ": balance " + balance + ", requested " + requested + " (cents)");
	}
}
