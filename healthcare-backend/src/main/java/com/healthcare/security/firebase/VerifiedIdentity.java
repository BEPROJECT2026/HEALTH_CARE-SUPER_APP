package com.healthcare.security.firebase;

/** Claims taken from a verified Firebase ID token. Roles are never read from the token. */
public record VerifiedIdentity(String uid, String email, boolean emailVerified, String name) {
}
