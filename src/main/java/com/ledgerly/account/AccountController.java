package com.ledgerly.account;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ledgerly.user.LedgerlyUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * HTTP layer: turns JSON requests into service calls and service results into JSON.
 * Every endpoint needs a login. "me" is the logged-in user, filled in by Spring Security.
 *
 * GET  /api/accounts               my accounts (ADMIN: all accounts)
 * POST /api/accounts               create an account owned by me
 * GET  /api/accounts/{id}          read an account (owner or ADMIN)
 * GET  /api/accounts/{id}/balance  read its balance (owner or ADMIN)
 */
@RestController
@RequestMapping("/api/accounts")
public class AccountController {

	/** What the client sends. There is deliberately no owner field: the owner is "me". */
	public record CreateAccountRequest(
			@NotBlank @Size(max = 100) String name,
			@NotBlank @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO code like CAD") String currency) {
	}

	/** What we send back. We never return the entity itself. */
	public record AccountResponse(UUID id, String name, String currency, UUID ownerId, Instant createdAt) {
		static AccountResponse from(Account a) {
			return new AccountResponse(a.getId(), a.getName(), a.getCurrency(), a.getOwnerId(), a.getCreatedAt());
		}
	}

	public record BalanceResponse(UUID accountId, long balance, String currency) {
	}

	private final AccountService service;

	public AccountController(AccountService service) {
		this.service = service;
	}

	@GetMapping
	public List<AccountResponse> list(@AuthenticationPrincipal LedgerlyUser me) {
		return service.listVisibleTo(me).stream().map(AccountResponse::from).toList();
	}

	@PostMapping
	public ResponseEntity<AccountResponse> create(@AuthenticationPrincipal LedgerlyUser me,
			@Valid @RequestBody CreateAccountRequest request) {
		Account account = service.create(me, request.name(), request.currency());
		return ResponseEntity
				.created(URI.create("/api/accounts/" + account.getId())) // 201 + Location header
				.body(AccountResponse.from(account));
	}

	@GetMapping("/{id}")
	public AccountResponse get(@AuthenticationPrincipal LedgerlyUser me, @PathVariable UUID id) {
		return AccountResponse.from(service.getVisibleTo(me, id));
	}

	@GetMapping("/{id}/balance")
	public BalanceResponse balance(@AuthenticationPrincipal LedgerlyUser me, @PathVariable UUID id) {
		Account account = service.getVisibleTo(me, id); // 403 / 404 happen here
		return new BalanceResponse(id, service.balanceOf(account), account.getCurrency());
	}
}
