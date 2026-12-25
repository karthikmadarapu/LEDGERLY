package com.ledgerly.transfer;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** HTTP 404 for an unknown transfer id. */
public class TransferNotFoundException extends ResponseStatusException {

	public TransferNotFoundException(UUID id) {
		super(HttpStatus.NOT_FOUND, "Transfer not found: " + id);
	}
}
