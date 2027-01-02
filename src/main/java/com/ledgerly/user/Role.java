package com.ledgerly.user;

/**
 * What a user is allowed to do. Stored as text in users.role (V5 only allows these two).
 * CUSTOMER: own accounts only. ADMIN: can view everything (and, later, do reversals).
 */
public enum Role {
	CUSTOMER, ADMIN
}
