package com.ledgerly.user;

import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creating users. The plain password only exists in memory for the moment it is hashed.
 */
@Service
public class UserService {

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;

	public UserService(UserRepository users, PasswordEncoder passwordEncoder) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public User register(String username, String rawPassword, Role role) {
		String normalized = username.toLowerCase(Locale.ROOT); // "Karthik" and "karthik" are the same person
		if (users.existsByUsername(normalized)) {
			throw new UsernameTakenException(normalized);
		}
		try {
			// bcrypt: slow on purpose and salted, so a stolen table of hashes is very hard to crack.
			return users.saveAndFlush(new User(normalized, passwordEncoder.encode(rawPassword), role));
		}
		catch (DataIntegrityViolationException raceWithAnotherRegister) {
			// Two sign-ups with the same name at the same moment: the UNIQUE constraint picks one.
			throw new UsernameTakenException(normalized);
		}
	}

	@Transactional(readOnly = true)
	public boolean exists(String username) {
		return users.existsByUsername(username.toLowerCase(Locale.ROOT));
	}
}
