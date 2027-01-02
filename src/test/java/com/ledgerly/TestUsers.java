package com.ledgerly;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;

import java.util.UUID;

import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.ledgerly.user.LedgerlyUser;
import com.ledgerly.user.Role;
import com.ledgerly.user.User;
import com.ledgerly.user.UserService;

/**
 * Test-only: creates REAL users (real bcrypt hash, saved in Postgres) with unique names.
 *
 * - HTTP tests log in with   .with(user.login())   which sends a real HTTP Basic header
 *   through the real security filter, exactly like  curl -u name:password.
 * - Service-level tests pass  user.principal()  (the same object Spring Security would create).
 */
final class TestUsers {

	static final String PASSWORD = "correct-horse-battery";

	private TestUsers() {
	}

	record TestUser(LedgerlyUser principal, String username, String password) {

		UUID id() {
			return principal.id();
		}

		RequestPostProcessor login() {
			return httpBasic(username, password);
		}
	}

	static TestUser customer(UserService users) {
		return create(users, Role.CUSTOMER);
	}

	static TestUser admin(UserService users) {
		return create(users, Role.ADMIN);
	}

	private static TestUser create(UserService users, Role role) {
		String name = role.name().toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8);
		User user = users.register(name, PASSWORD, role);
		return new TestUser(new LedgerlyUser(user), user.getUsername(), PASSWORD);
	}
}
