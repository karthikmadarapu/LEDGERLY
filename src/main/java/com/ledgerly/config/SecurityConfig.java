package com.ledgerly.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Week 1 security:
 * - /actuator/health is public so Render can probe it.
 * - /api/** is public and has CSRF turned off, so the API can be tested with curl/Postman.
 * - everything else still requires login.
 * Replaced with real customer/admin roles in week 2.
 */
@Configuration
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/actuator/health").permitAll()
				.requestMatchers("/api/**").permitAll() // WEEK 1 ONLY: lock down in week 2
				.anyRequest().authenticated())
			// CSRF protects browser form posts that rely on a login cookie.
			// The JSON API uses no cookie yet, so CSRF only gets in the way there.
			.csrf(csrf -> csrf.ignoringRequestMatchers("/api/**"))
			.formLogin(Customizer.withDefaults());
		return http.build();
	}
}
