package com.healthcare.emergency;

import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ResourceNotFoundException;
import com.healthcare.emergency.dto.SosRequest;
import com.healthcare.emergency.service.EmergencyService;
import com.healthcare.notification.service.InboxService;
import com.healthcare.support.PostgresIntegrationTest;
import com.healthcare.support.TestFixtures;
import com.healthcare.user.entity.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class EmergencyIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private EmergencyService emergency;

    @Autowired
    private InboxService inbox;

    @Autowired
    private TestFixtures fixtures;

    @Autowired
    private JdbcTemplate jdbc;

    private static SosRequest gps(String clientId, String address) {
        return new SosRequest(clientId, "Medical assistance", address, "GPS", new BigDecimal("18.520430"),
                new BigDecimal("73.856743"), new BigDecimal("12.5"), Instant.now().toString());
    }

    private long count(String table, Long userId) {
        return jdbc.queryForObject("select count(*) from " + table + " where user_id = ?", Long.class, userId);
    }

    @Test
    void exactRetryReplaysAndChangedPayloadConflicts() {
        TestFixtures.PatientRef p = fixtures.patient();
        var actor = actor(p.userId(), Role.PATIENT);
        SosRequest request = gps("sos-key-000001", "Near the station gate");
        EmergencyService.Created first = emergency.create(actor, request, "sos-key-000001");
        EmergencyService.Created replay = emergency.create(actor, request, "sos-key-000001");
        assertFalse(first.replayed());
        assertTrue(replay.replayed());
        assertEquals(first.response().id(), replay.response().id());
        assertEquals(1, count("notifications", p.userId()));

        ConflictException changed = assertThrows(ConflictException.class, () ->
                emergency.create(actor, gps("sos-key-000001", "A different address"), "sos-key-000001"));
        assertEquals("IDEMPOTENCY_KEY_REUSED", changed.getCode());
    }

    @Test
    void onlyOneOpenRequestAndRejectedAttemptLeavesNoNotification() {
        TestFixtures.PatientRef p = fixtures.patient();
        var actor = actor(p.userId(), Role.PATIENT);
        emergency.create(actor, gps("sos-key-000002", "Home address one"), null);
        long notifications = count("notifications", p.userId());
        long outbox = count("outbox_events", p.userId());

        ConflictException second = assertThrows(ConflictException.class, () ->
                emergency.create(actor, gps("sos-key-000003", "Home address two"), null));
        assertEquals("ACTIVE_REQUEST_EXISTS", second.getCode());
        assertEquals(notifications, count("notifications", p.userId()));
        assertEquals(outbox, count("outbox_events", p.userId()));
    }

    @Test
    void notificationAndOutboxCommitWithTheRequest() {
        TestFixtures.PatientRef p = fixtures.patient();
        var created = emergency.create(actor(p.userId(), Role.PATIENT), gps("sos-key-000004", "Office lobby"), null);
        Long outboxForRequest = jdbc.queryForObject(
                "select count(*) from outbox_events where aggregate_type = 'EMERGENCY_REQUEST' and aggregate_id = ?",
                Long.class, Long.valueOf(created.response().id()));
        assertEquals(Long.valueOf(1L), outboxForRequest);
        assertNull(created.response().etaMinutes());
        assertNull(created.response().ambulance());
        assertFalse(created.response().dispatchIntegrated());
    }

    @Test
    void staleGpsAndPendingOnlyCancellation() {
        TestFixtures.PatientRef p = fixtures.patient();
        var actor = actor(p.userId(), Role.PATIENT);
        SosRequest stale = new SosRequest("sos-key-000005", "Medical assistance", "Somewhere", "GPS", new BigDecimal("18.5"),
                new BigDecimal("73.8"), new BigDecimal("10"), Instant.now().minusSeconds(3600).toString());
        assertThrows(com.healthcare.common.exception.UnprocessableException.class, () -> emergency.create(actor, stale, null));

        var created = emergency.create(actor, new SosRequest("sos-key-000006", "Other emergency", "Main street landmark",
                "MANUAL", null, null, null, null), null);
        var cancelled = emergency.cancel(actor, created.response().id(), "False alarm");
        assertEquals("CANCELLED", cancelled.status());
        assertThrows(ConflictException.class, () -> emergency.cancel(actor, created.response().id(), "Again"));
        assertNull(emergency.active(actor));
    }

    @Test
    void inboxIsAccountScoped() {
        TestFixtures.PatientRef owner = fixtures.patient();
        TestFixtures.PatientRef other = fixtures.patient();
        emergency.create(actor(owner.userId(), Role.PATIENT), gps("sos-key-000007", "Owner address"), null);
        var ownerInbox = inbox.list(actor(owner.userId(), Role.PATIENT));
        assertFalse(ownerInbox.isEmpty());
        assertTrue(inbox.list(actor(other.userId(), Role.PATIENT)).isEmpty());
        assertThrows(ResourceNotFoundException.class, () -> inbox.markRead(actor(other.userId(), Role.PATIENT), ownerInbox.get(0).id()));
        assertTrue(inbox.markRead(actor(owner.userId(), Role.PATIENT), ownerInbox.get(0).id()).read());
    }
}
