package com.ledgerly.idempotency;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * The client reused an idempotency key for a DIFFERENT request (e.g. 500 first, 900 now).
 * We refuse instead of silently returning the old result. HTTP 422.
 */
public class IdempotencyKeyReusedException extends ResponseStatusException {

	public IdempotencyKeyReusedException(String key) {
		super(HttpStatus.UNPROCESSABLE_CONTENT,
				"Idempotency-Key '" + key + "' was already used for a different request");
	}
}
