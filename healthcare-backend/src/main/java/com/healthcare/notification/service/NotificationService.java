package com.healthcare.notification.service;

import com.healthcare.notification.entity.Notification;
import com.healthcare.notification.entity.OutboxEvent;
import com.healthcare.notification.repository.NotificationRepository;
import com.healthcare.notification.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Writes an inbox notification and its outbox event inside the caller's business
 * transaction, so the state change and its notification commit (or roll back) together.
 * Delivery to devices happens after commit and never affects the business result.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public record OutboxCreated(Long outboxEventId) {
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Notification notify(Long userId, String type, String title, String message, String actionUrl,
                               String aggregateType, Long aggregateId) {
        Instant now = Instant.now(clock);
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setType(type);
        notification.setTitle(truncate(title, 200));
        notification.setMessage(truncate(message, 1000));
        notification.setActionUrl(actionUrl != null && actionUrl.startsWith("/") && !actionUrl.startsWith("//")
                ? truncate(actionUrl, 255) : null);
        notification.setCreatedAt(now);
        notification = notificationRepository.save(notification);

        OutboxEvent event = new OutboxEvent();
        event.setEventType(type);
        event.setAggregateType(aggregateType);
        event.setAggregateId(aggregateId);
        event.setUserId(userId);
        event.setNotificationId(notification.getId());
        event.setStatus(OutboxEvent.Status.PENDING);
        event.setAttempts(0);
        event.setAvailableAt(now);
        event.setCreatedAt(now);
        event = outboxEventRepository.save(event);
        events.publishEvent(new OutboxCreated(event.getId()));
        return notification;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
