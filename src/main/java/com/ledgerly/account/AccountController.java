package com.ledgerly.account;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * HTTP layer: turns JSON requests into service calls and service results into JSON.
 *
 * POST /api/accounts               create an account
 * GET  /api/accounts/{id}          read an account
 * GET  /api/accounts/{id}/balance  read its balance (sum of ledger entries)
 */
@RestController
@RequestMapping("/api/accounts")
public class AccountController {

	/** What the client sends. @Valid checks these rules and returns 400 if they fail. */
	public record CreateAccountRequest(
			@NotBlank @Size(max = 100) String name,
			@NotBlank @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO code like CAD") String currency) {
	}

	/** What we send back. We never return the entity itself. */
	public record AccountResponse(UUID id, String name, String currency, Instant createdAt) {
		static AccountResponse from(Account a) {
			return new AccountResponse(a.getId(), a.getName(), a.getCurrency(), a.getCreatedAt());
		}
	}

	public record BalanceResponse(UUID accountId, long balance, String currency) {
	}

	private final AccountService service;

	public AccountController(AccountService service) {
		this.service = service;
	}

	@PostMapping
	public ResponseEntity<AccountResponse> create(@Valid @RequestBody CreateAccountRequest request) {
		Account account = service.create(request.name(), request.currency());
		return ResponseEntity
				.created(URI.create("/api/accounts/" + account.getId())) // 201 + Location header
				.body(AccountResponse.from(account));
	}

	@GetMapping("/{id}")
	public AccountResponse get(@PathVariable UUID id) {
		return AccountResponse.from(service.get(id));
	}

	@GetMapping("/{id}/balance")
	public BalanceResponse balance(@PathVariable UUID id) {
		Account account = service.get(id);
		return new BalanceResponse(id, service.balance(id), account.getCurrency());
	}
}
