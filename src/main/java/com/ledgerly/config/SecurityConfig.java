package com.ledgerly.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Week 2 security (replaces the week 1 "everything open" setup).
 *
 * - Login: HTTP Basic. Every request carries username + password (curl -u name:pass).
 *   No login page, no session, no cookie.
 * - Public: /actuator/health (Render's probe), POST /api/auth/register (sign up), /error.
 * - Everything else: must be logged in, otherwise 401.
 * - Who may touch WHICH account (403) is checked in the services, because it depends on the data.
 */
@Configuration
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/actuator/health").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/auth/register").permitAll()
				// Spring forwards failed requests to /error. If that needed a login, a public
				// request with a mistake (e.g. a bad register body) would come back as 401, not 400.
				.requestMatchers("/error").permitAll()
				// Staff-only area (reversals in item 4 will live here). Customers get 403.
				.requestMatchers("/api/admin/**").hasRole("ADMIN")
				.anyRequest().authenticated())
			.httpBasic(Customizer.withDefaults())
			// Stateless: nothing is remembered between requests; each one proves who it is.
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			// CSRF attacks ride on a browser cookie. No session = no cookie = nothing to protect.
			.csrf(csrf -> csrf.disable());
		return http.build();
	}

	/** bcrypt by default. Hashes are stored as "{bcrypt}$2a$10$..." so the algorithm can change later. */
	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}
}
