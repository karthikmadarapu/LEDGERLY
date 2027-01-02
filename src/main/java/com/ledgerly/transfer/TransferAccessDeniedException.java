package com.ledgerly.transfer;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The caller owns neither side of this transfer (and isn't ADMIN). HTTP 403 Forbidden. */
public class TransferAccessDeniedException extends ResponseStatusException {

	public TransferAccessDeniedException(UUID transferId) {
		super(HttpStatus.FORBIDDEN, "You don't have access to transfer " + transferId);
	}
}
