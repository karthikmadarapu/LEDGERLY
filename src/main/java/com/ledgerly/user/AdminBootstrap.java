package com.ledgerly.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the first ADMIN when the app starts, from environment variables:
 *   LEDGERLY_ADMIN_USERNAME, LEDGERLY_ADMIN_PASSWORD   (set them in Render's dashboard)
 *
 * Why not in a Flyway migration? Migrations are in Git, so the password would be public.
 * Environment variables stay on the server.
 *
 * - Not set        -> warning in the log, app runs without an admin.
 * - User exists    -> nothing happens (an existing password is never overwritten).
 * - Otherwise      -> the admin is created.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

	private final UserService users;
	private final String username;
	private final String password;

	public AdminBootstrap(UserService users,
			@Value("${ledgerly.admin.username:}") String username,
			@Value("${ledgerly.admin.password:}") String password) {
		this.users = users;
		this.username = username;
		this.password = password;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (username.isBlank() || password.isBlank()) {
			log.warn("No admin configured: set LEDGERLY_ADMIN_USERNAME and LEDGERLY_ADMIN_PASSWORD to create one.");
			return;
		}
		if (password.length() < 8) {
			log.warn("LEDGERLY_ADMIN_PASSWORD is shorter than 8 characters: admin not created.");
			return;
		}
		if (users.exists(username)) {
			log.info("Admin user '{}' already exists.", username); // never log the password
			return;
		}
		users.register(username, password, Role.ADMIN);
		log.info("Created admin user '{}'.", username);
	}
}
