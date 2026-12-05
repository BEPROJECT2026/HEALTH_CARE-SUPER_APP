CREATE TABLE emergency_requests (
    id BIGSERIAL PRIMARY KEY,
    request_ref VARCHAR(30) NOT NULL UNIQUE,
    patient_id BIGINT NOT NULL REFERENCES patients(id),
    client_request_id VARCHAR(100) NOT NULL,
    emergency_type VARCHAR(100) NOT NULL,
    address TEXT NOT NULL,
    location_source VARCHAR(10) NOT NULL CHECK (location_source IN ('GPS', 'MANUAL')),
    latitude NUMERIC(9, 6) CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
    longitude NUMERIC(9, 6) CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180),
    accuracy_meters NUMERIC(10, 2) CHECK (accuracy_meters IS NULL OR accuracy_meters >= 0),
    location_captured_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL
        CHECK (status IN ('PENDING', 'DISPATCHED', 'EN_ROUTE', 'ARRIVED', 'RESOLVED', 'CANCELLED')),
    cancellation_reason TEXT,
    cancelled_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ux_emergency_client_request UNIQUE (patient_id, client_request_id),
    CONSTRAINT chk_gps_fields CHECK (
        location_source <> 'GPS'
        OR (latitude IS NOT NULL AND longitude IS NOT NULL AND accuracy_meters IS NOT NULL
            AND location_captured_at IS NOT NULL))
);
-- One open request per patient.
CREATE UNIQUE INDEX ux_emergency_one_active
    ON emergency_requests(patient_id)
    WHERE status IN ('PENDING', 'DISPATCHED', 'EN_ROUTE', 'ARRIVED');
CREATE INDEX idx_emergency_patient ON emergency_requests(patient_id, created_at DESC);

CREATE TABLE emergency_request_events (
    id BIGSERIAL PRIMARY KEY,
    request_id BIGINT NOT NULL REFERENCES emergency_requests(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL,
    actor_user_id BIGINT REFERENCES users(id),
    occurred_at TIMESTAMPTZ NOT NULL
);

-- Durable, account-scoped inbox. This is the source of truth; push is best-effort.
CREATE TABLE notifications (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    notification_type VARCHAR(50) NOT NULL,
    title VARCHAR(200) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    action_url VARCHAR(255),
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_notifications_user ON notifications(user_id, created_at DESC);
CREATE INDEX idx_notifications_unread ON notifications(user_id) WHERE read_at IS NULL;

CREATE TABLE device_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    token TEXT NOT NULL,
    platform VARCHAR(20) NOT NULL CHECK (platform IN ('WEB', 'ANDROID', 'IOS')),
    created_at TIMESTAMPTZ NOT NULL,
    last_seen_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_device_tokens_user ON device_tokens(user_id);

-- Written in the same transaction as the business change; processed after commit.
CREATE TABLE outbox_events (
    id BIGSERIAL PRIMARY KEY,
    event_type VARCHAR(60) NOT NULL,
    aggregate_type VARCHAR(60) NOT NULL,
    aggregate_id BIGINT NOT NULL,
    user_id BIGINT REFERENCES users(id),
    notification_id BIGINT REFERENCES notifications(id),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'PROCESSED', 'SKIPPED', 'FAILED')),
    attempts INT NOT NULL DEFAULT 0,
    last_error VARCHAR(200),
    available_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    processed_at TIMESTAMPTZ
);
CREATE INDEX idx_outbox_pending ON outbox_events(available_at) WHERE status = 'PENDING';
