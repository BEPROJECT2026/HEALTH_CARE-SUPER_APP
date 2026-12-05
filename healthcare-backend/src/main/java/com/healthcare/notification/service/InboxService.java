package com.healthcare.notification.service;

import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.common.util.Hashing;
import com.healthcare.common.util.Ids;
import com.healthcare.notification.dto.DeviceTokenRequest;
import com.healthcare.notification.dto.NotificationResponse;
import com.healthcare.notification.entity.DeviceToken;
import com.healthcare.notification.entity.Notification;
import com.healthcare.notification.repository.DeviceTokenRepository;
import com.healthcare.notification.repository.NotificationRepository;
import com.healthcare.security.principal.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Account-scoped inbox. Every query is keyed by the authenticated user ID. */
@Service
@RequiredArgsConstructor
public class InboxService {

    private final NotificationRepository notificationRepository;
    private final DeviceTokenRepository deviceTokenRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<NotificationResponse> list(Actor actor) {
        return notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(actor.userId(), PageRequest.of(0, 200))
                .stream().map(NotificationResponse::from).toList();
    }

    @Transactional
    public NotificationResponse markRead(Actor actor, String rawId) {
        Notification n = notificationRepository.findByIdAndUserId(Ids.parse(rawId, "Notification"), actor.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (n.getReadAt() == null) {
            n.setReadAt(Instant.now(clock));
        }
        return NotificationResponse.from(n);
    }

    @Transactional
    public Map<String, Integer> markAllRead(Actor actor) {
        return Map.of("updated", notificationRepository.markAllRead(actor.userId(), Instant.now(clock)));
    }

    /** Registers or re-binds a device token to the caller (token rotation moves it to the newest account). */
    @Transactional
    public void registerDevice(Actor actor, DeviceTokenRequest request) {
        String hash = Hashing.sha256Hex(request.token());
        Instant now = Instant.now(clock);
        DeviceToken token = deviceTokenRepository.findByTokenHash(hash).orElseGet(DeviceToken::new);
        if (token.getId() == null) {
            token.setTokenHash(hash);
            token.setToken(request.token());
            token.setCreatedAt(now);
        }
        token.setUserId(actor.userId());
        token.setPlatform(request.platform() == null ? "WEB" : request.platform());
        token.setLastSeenAt(now);
        deviceTokenRepository.save(token);
    }

    @Transactional
    public void removeDevice(Actor actor, String rawToken) {
        deviceTokenRepository.findByTokenHash(Hashing.sha256Hex(rawToken))
                .filter(t -> t.getUserId().equals(actor.userId()))
                .ifPresent(deviceTokenRepository::delete);
    }
}
