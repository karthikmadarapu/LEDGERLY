package com.ledgerly.user;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The logged-in user, as Spring Security holds it for the current request.
 *
 * Controllers get it with:  @AuthenticationPrincipal LedgerlyUser me
 * This is the ONLY trusted source of "who is calling". Never read a user id from the request body.
 */
public class LedgerlyUser implements UserDetails {

	private final UUID id;
	private final String username;
	private final String passwordHash;
	private final Role role;

	public LedgerlyUser(User user) {
		this.id = user.getId();
		this.username = user.getUsername();
		this.passwordHash = user.getPasswordHash();
		this.role = user.getRole();
	}

	public UUID id() {
		return id;
	}

	public Role role() {
		return role;
	}

	public boolean isAdmin() {
		return role == Role.ADMIN;
	}

	/** Spring's convention: roles are authorities named "ROLE_...", so hasRole("ADMIN") matches "ROLE_ADMIN". */
	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
	}

	@Override
	public String getPassword() {
		return passwordHash; // Spring compares the typed password against this hash
	}

	@Override
	public String getUsername() {
		return username;
	}

	@Override
	public boolean isAccountNonExpired() {
		return true;
	}

	@Override
	public boolean isAccountNonLocked() {
		return true;
	}

	@Override
	public boolean isCredentialsNonExpired() {
		return true;
	}

	@Override
	public boolean isEnabled() {
		return true;
	}
}
