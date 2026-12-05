package com.healthcare.security.config;

import com.google.firebase.FirebaseApp;

import java.util.Optional;

/**
 * Holds the initialized Firebase app, if any. A plain {@code Optional<FirebaseApp>} bean
 * cannot be used because Spring treats {@code Optional} injection points as optional
 * dependencies on {@code FirebaseApp} itself.
 */
public final class FirebaseAppProvider {

    private final FirebaseApp app;

    public FirebaseAppProvider(FirebaseApp app) {
        this.app = app;
    }

    public Optional<FirebaseApp> get() {
        return Optional.ofNullable(app);
    }
}
