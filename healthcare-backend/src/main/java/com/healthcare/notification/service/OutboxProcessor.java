package com.healthcare.notification.service;

import com.healthcare.config.AppProperties;
import com.healthcare.notification.entity.DeviceToken;
import com.healthcare.notification.entity.OutboxEvent;
import com.healthcare.notification.push.PushSender;
import com.healthcare.notification.repository.DeviceTokenRepository;
import com.healthcare.notification.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Processes outbox events after commit. The inbox row already exists, so the in-app
 * inbox works whether or not push is configured. Push uses generic text only.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxProcessor {

    static final String PUSH_TITLE = "HealthConnect";
    static final String PUSH_BODY = "You have a new update. Open the app to view it.";

    private final OutboxEventRepository outboxRepository;
    private final DeviceTokenRepository deviceTokenRepository;
    private final PushSender pushSender;
    private final AppProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterCommit(NotificationService.OutboxCreated created) {
        try {
            transactionTemplate.executeWithoutResult(status -> process(created.outboxEventId()));
        } catch (RuntimeException e) {
            log.warn("Outbox event {} will be retried by the poller ({})", created.outboxEventId(), e.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:15000}", initialDelay = 10000)
    public void poll() {
        List<Long> due = outboxRepository.findDueIds(OutboxEvent.Status.PENDING, Instant.now(clock), PageRequest.of(0, 50));
        for (Long id : due) {
            try {
                transactionTemplate.executeWithoutResult(status -> process(id));
            } catch (RuntimeException e) {
                log.warn("Outbox event {} processing failed ({})", id, e.getClass().getSimpleName());
            }
        }
    }

    /** Must run in a transaction. Locks the row so the poller and the after-commit hook cannot both send. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void process(Long id) {
        // Lock first so the status read is current; a concurrent processor waits, then sees a finished event.
        OutboxEvent event = outboxRepository.lockForProcessing(id).orElse(null);
        if (event == null || event.getStatus() != OutboxEvent.Status.PENDING) {
            return;
        }
        Instant now = Instant.now(clock);
        event.setAttempts(event.getAttempts() + 1);

        if (!pushSender.enabled()) {
            finish(event, OutboxEvent.Status.SKIPPED, "PUSH_DISABLED", now);
            return;
        }
        List<DeviceToken> tokens = event.getUserId() == null ? List.of() : deviceTokenRepository.findByUserId(event.getUserId());
        if (tokens.isEmpty()) {
            finish(event, OutboxEvent.Status.SKIPPED, "NO_REGISTERED_DEVICE", now);
            return;
        }
        int sent = 0;
        int failed = 0;
        for (DeviceToken token : tokens) {
            PushSender.Result result = pushSender.send(token.getToken(), PUSH_TITLE, PUSH_BODY,
                    String.valueOf(event.getNotificationId()));
            switch (result) {
                case SENT -> sent++;
                case INVALID_TOKEN -> deviceTokenRepository.delete(token);
                default -> failed++;
            }
        }
        if (sent > 0 || failed == 0) {
            // "PROCESSED" means accepted by the push provider for at least one device, not that a person read it.
            finish(event, sent > 0 ? OutboxEvent.Status.PROCESSED : OutboxEvent.Status.SKIPPED,
                    sent > 0 ? null : "NO_VALID_DEVICE", now);
        } else if (event.getAttempts() >= properties.getOutbox().getMaxAttempts()) {
            finish(event, OutboxEvent.Status.FAILED, "PUSH_PROVIDER_ERROR", now);
        } else {
            event.setLastError("PUSH_PROVIDER_ERROR");
            event.setAvailableAt(now.plusSeconds(30L * (1L << Math.min(event.getAttempts(), 6))));
            outboxRepository.save(event);
        }
    }

    private void finish(OutboxEvent event, OutboxEvent.Status status, String reason, Instant now) {
        event.setStatus(status);
        event.setLastError(reason);
        event.setProcessedAt(now);
        outboxRepository.save(event);
    }
}
