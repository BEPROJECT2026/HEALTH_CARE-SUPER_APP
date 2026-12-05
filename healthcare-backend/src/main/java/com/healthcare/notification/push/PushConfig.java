package com.healthcare.notification.push;

import com.google.firebase.FirebaseApp;
import com.healthcare.config.AppProperties;
import com.healthcare.security.config.FirebaseAppProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.Optional;

@Slf4j
@Configuration
@EnableAsync
public class PushConfig {

    @Bean
    public PushSender pushSender(AppProperties properties, FirebaseAppProvider provider) {
        Optional<FirebaseApp> firebaseApp = provider.get();
        if (properties.getPush().isFcmEnabled() && firebaseApp.isPresent()) {
            log.info("FCM push delivery enabled");
            return new FcmPushSender(firebaseApp.get());
        }
        if (properties.getPush().isFcmEnabled()) {
            log.warn("FCM requested but Firebase Admin is not initialized; push stays disabled");
        }
        return new DisabledPushSender();
    }
}
