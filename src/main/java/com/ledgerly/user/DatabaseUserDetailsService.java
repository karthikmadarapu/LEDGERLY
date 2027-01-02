package com.ledgerly.user;

import java.util.Locale;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Spring Security calls this on every request that carries a username and password:
 * "give me the user with this name, and I'll check the password against their hash."
 * Because this bean exists, Spring no longer generates its own in-memory user and password.
 */
@Service
public class DatabaseUserDetailsService implements UserDetailsService {

	private final UserRepository users;

	public DatabaseUserDetailsService(UserRepository users) {
		this.users = users;
	}

	@Override
	@Transactional(readOnly = true)
	public UserDetails loadUserByUsername(String username) {
		return users.findByUsername(username.toLowerCase(Locale.ROOT))
				.map(LedgerlyUser::new)
				// Spring turns this into a plain 401. It never tells the caller whether
				// the username or the password was wrong.
				.orElseThrow(() -> new UsernameNotFoundException("Bad credentials"));
	}
}
