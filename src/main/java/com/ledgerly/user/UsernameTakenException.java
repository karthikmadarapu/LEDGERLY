package com.ledgerly.user;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Someone already registered this username. HTTP 409 Conflict. */
public class UsernameTakenException extends ResponseStatusException {

	public UsernameTakenException(String username) {
		super(HttpStatus.CONFLICT, "Username '" + username + "' is already taken");
	}
}
