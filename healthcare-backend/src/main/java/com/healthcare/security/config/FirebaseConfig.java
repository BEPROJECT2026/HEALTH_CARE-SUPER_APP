package com.healthcare.security.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Initializes Firebase Admin from (in order) inline service-account JSON, a file path,
 * or Google Application Default Credentials when explicitly enabled.
 *
 * <p>If no credentials are configured the application still starts, but every bearer
 * token is rejected with 401 (fail closed). Set {@code firebase.required=true} in
 * production to refuse to start instead.
 */
@Slf4j
@Configuration
public class FirebaseConfig {

    @Value("${firebase.credentials.json:}")
    private String credentialsJson;

    @Value("${firebase.credentials.path:}")
    private String credentialsPath;

    @Value("${firebase.credentials.use-adc:false}")
    private boolean useApplicationDefault;

    @Value("${firebase.project-id:}")
    private String projectId;

    @Value("${firebase.required:false}")
    private boolean required;

    @Bean
    public FirebaseAppProvider firebaseAppProvider() {
        if (!FirebaseApp.getApps().isEmpty()) {
            return new FirebaseAppProvider(FirebaseApp.getInstance());
        }
        try (InputStream credentials = openCredentials()) {
            GoogleCredentials google;
            if (credentials != null) {
                google = GoogleCredentials.fromStream(credentials);
            } else if (useApplicationDefault) {
                google = GoogleCredentials.getApplicationDefault();
            } else {
                return unavailable("no Firebase Admin credentials configured");
            }
            FirebaseOptions.Builder options = FirebaseOptions.builder().setCredentials(google);
            if (StringUtils.hasText(projectId)) {
                options.setProjectId(projectId);
            }
            FirebaseApp app = FirebaseApp.initializeApp(options.build());
            log.info("Firebase Admin initialized");
            return new FirebaseAppProvider(app);
        } catch (Exception e) {
            // Do not log the exception message: it can include credential fragments or paths.
            return unavailable("Firebase Admin initialization failed (" + e.getClass().getSimpleName() + ")");
        }
    }

    private InputStream openCredentials() throws Exception {
        if (StringUtils.hasText(credentialsJson) && !"{}".equals(credentialsJson.trim())) {
            return new ByteArrayInputStream(credentialsJson.getBytes(StandardCharsets.UTF_8));
        }
        if (StringUtils.hasText(credentialsPath)) {
            // Trim: stray spaces after the path in .env would otherwise make the file "not found".
            return new FileInputStream(credentialsPath.trim());
        }
        return null;
    }

    private FirebaseAppProvider unavailable(String reason) {
        if (required) {
            throw new IllegalStateException("Firebase is required but unavailable: " + reason);
        }
        log.warn("Firebase authentication disabled: {}. All bearer tokens will be rejected.", reason);
        return new FirebaseAppProvider(null);
    }
}
