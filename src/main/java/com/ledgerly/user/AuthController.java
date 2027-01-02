package com.ledgerly.user;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * POST /api/auth/register   public: anyone can sign up, always as a CUSTOMER.
 *
 * There is no login endpoint: with HTTP Basic, every request carries the username and password
 * (curl -u name:password ...), and Spring Security checks them before the request reaches us.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	public record RegisterRequest(
			@NotBlank @Pattern(regexp = "[A-Za-z0-9._-]{3,50}",
					message = "3-50 characters: letters, digits, '.', '_' or '-'") String username,
			// bcrypt only uses the first 72 bytes of a password, so longer ones are refused.
			@NotBlank @Size(min = 8, max = 72) String password) {
	}

	/** Never includes the password or its hash. */
	public record UserResponse(UUID id, String username, Role role) {
	}

	private final UserService users;

	public AuthController(UserService users) {
		this.users = users;
	}

	@PostMapping("/register")
	public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
		// The role is fixed here. Nothing the client sends can make them an ADMIN.
		User user = users.register(request.username(), request.password(), Role.CUSTOMER);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(new UserResponse(user.getId(), user.getUsername(), user.getRole()));
	}
}
