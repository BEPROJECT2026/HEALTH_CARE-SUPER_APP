package com.healthcare.notification;

import com.healthcare.config.AppProperties;
import com.healthcare.notification.entity.DeviceToken;
import com.healthcare.notification.entity.OutboxEvent;
import com.healthcare.notification.push.DisabledPushSender;
import com.healthcare.notification.push.PushSender;
import com.healthcare.notification.repository.DeviceTokenRepository;
import com.healthcare.notification.repository.OutboxEventRepository;
import com.healthcare.notification.service.OutboxProcessor;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OutboxProcessorTest {

    private final OutboxEventRepository outbox = mock(OutboxEventRepository.class);
    private final DeviceTokenRepository tokens = mock(DeviceTokenRepository.class);

    private OutboxEvent pending() {
        OutboxEvent e = new OutboxEvent();
        e.setId(1L);
        e.setUserId(5L);
        e.setNotificationId(11L);
        e.setStatus(OutboxEvent.Status.PENDING);
        e.setAvailableAt(Instant.now());
        e.setCreatedAt(Instant.now());
        when(outbox.lockForProcessing(1L)).thenReturn(Optional.of(e));
        return e;
    }

    private OutboxProcessor processor(PushSender sender) {
        return new OutboxProcessor(outbox, tokens, sender, new AppProperties(), mock(TransactionTemplate.class), Clock.systemUTC());
    }

    @Test
    void disabledPushIsRecordedAsSkippedNotDelivered() {
        OutboxEvent e = pending();
        processor(new DisabledPushSender()).process(1L);
        assertEquals(OutboxEvent.Status.SKIPPED, e.getStatus());
        assertEquals("PUSH_DISABLED", e.getLastError());
    }

    @Test
    void pushUsesGenericTextAndRemovesInvalidTokens() {
        OutboxEvent e = pending();
        DeviceToken good = new DeviceToken();
        good.setToken("good");
        DeviceToken stale = new DeviceToken();
        stale.setToken("stale");
        when(tokens.findByUserId(5L)).thenReturn(List.of(good, stale));
        PushSender sender = mock(PushSender.class);
        when(sender.enabled()).thenReturn(true);
        when(sender.send(eq("good"), anyString(), anyString(), anyString())).thenReturn(PushSender.Result.SENT);
        when(sender.send(eq("stale"), anyString(), anyString(), anyString())).thenReturn(PushSender.Result.INVALID_TOKEN);

        processor(sender).process(1L);

        verify(sender).send("good", "HealthConnect", "You have a new update. Open the app to view it.", "11");
        verify(tokens).delete(stale);
        assertEquals(OutboxEvent.Status.PROCESSED, e.getStatus());
    }

    @Test
    void alreadyProcessedEventsAreNotSentTwice() {
        OutboxEvent e = pending();
        e.setStatus(OutboxEvent.Status.PROCESSED);
        PushSender sender = mock(PushSender.class);
        processor(sender).process(1L);
        verifyNoInteractions(sender);
    }
}
