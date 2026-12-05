package com.healthcare.security.firebase;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;
import com.healthcare.common.exception.UnauthorizedException;
import com.healthcare.config.AppProperties;
import com.healthcare.security.config.FirebaseAppProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Optional;

/** Verifies Firebase ID tokens (signature, audience, expiry and, by default, revocation). Fails closed. */
@Component
public class FirebaseTokenVerifier {

    private final Optional<FirebaseApp> firebaseApp;
    private final boolean checkRevoked;

    public FirebaseTokenVerifier(FirebaseAppProvider firebaseApp, AppProperties properties) {
        this.firebaseApp = firebaseApp.get();
        this.checkRevoked = properties.getSecurity().isCheckRevoked();
    }

    public VerifiedIdentity verify(String idToken) {
        if (!StringUtils.hasText(idToken) || idToken.length() > 4096) {
            throw new UnauthorizedException("INVALID_TOKEN", "Sign in again to continue");
        }
        FirebaseApp app = firebaseApp.orElseThrow(() ->
                new UnauthorizedException("AUTHENTICATION_UNAVAILABLE", "Authentication is not configured on this server"));
        try {
            FirebaseToken token = FirebaseAuth.getInstance(app).verifyIdToken(idToken, checkRevoked);
            if (!StringUtils.hasText(token.getUid())) {
                throw new UnauthorizedException("INVALID_TOKEN", "Sign in again to continue");
            }
            return new VerifiedIdentity(token.getUid(), token.getEmail(), token.isEmailVerified(), token.getName());
        } catch (FirebaseAuthException e) {
            throw new UnauthorizedException("INVALID_TOKEN", "Your session is invalid, expired or revoked. Sign in again");
        } catch (IllegalArgumentException e) {
            throw new UnauthorizedException("INVALID_TOKEN", "Sign in again to continue");
        }
    }
}
