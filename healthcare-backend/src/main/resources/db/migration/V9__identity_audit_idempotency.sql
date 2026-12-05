-- Phase 1 hardening: profile fields used by the clients, provider membership,
-- server-side security audit and request idempotency.

ALTER TABLE patients
    ADD COLUMN allergies TEXT,
    ADD COLUMN chronic_conditions TEXT,
    ADD COLUMN emergency_contact_relationship VARCHAR(100),
    ADD COLUMN address_city VARCHAR(100),
    ADD COLUMN address_state VARCHAR(100),
    ADD COLUMN address_postal_code VARCHAR(20);

ALTER TABLE patients
    ADD CONSTRAINT chk_patients_gender
        CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER', 'PREFER_NOT_TO_SAY'))
        NOT VALID;

ALTER TABLE users
    ADD CONSTRAINT chk_users_role
        CHECK (role IN ('PATIENT', 'DOCTOR', 'HOSPITAL', 'PHARMACY', 'DIAGNOSTIC_CENTER',
                        'AMBULANCE_PROVIDER', 'BLOOD_BANK', 'ADMIN'))
        NOT VALID;

-- Hospital membership gains lifecycle and provenance. Existing rows stay active.
ALTER TABLE user_hospitals
    ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN granted_by_user_id BIGINT REFERENCES users(id),
    ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT now();

CREATE INDEX IF NOT EXISTS idx_user_hospitals_hospital ON user_hospitals(hospital_id);

-- Membership for non-hospital provider facilities (pharmacy, diagnostic center, blood bank).
CREATE TABLE facility_memberships (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    facility_type VARCHAR(40) NOT NULL
        CHECK (facility_type IN ('PHARMACY', 'DIAGNOSTIC_CENTER', 'BLOOD_BANK')),
    facility_id BIGINT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    granted_by_user_id BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_facility_membership UNIQUE (user_id, facility_type, facility_id)
);
CREATE INDEX idx_facility_memberships_facility ON facility_memberships(facility_type, facility_id);

-- Append-only security audit trail. No tokens, file contents or raw clinical text.
CREATE TABLE audit_events (
    id BIGSERIAL PRIMARY KEY,
    occurred_at TIMESTAMPTZ NOT NULL,
    actor_user_id BIGINT REFERENCES users(id),
    actor_role VARCHAR(50),
    action VARCHAR(100) NOT NULL,
    resource_type VARCHAR(60) NOT NULL,
    resource_id BIGINT,
    patient_id BIGINT REFERENCES patients(id),
    outcome VARCHAR(20) NOT NULL CHECK (outcome IN ('SUCCESS', 'DENIED', 'FAILURE')),
    reason_code VARCHAR(100),
    ip_address VARCHAR(50)
);
CREATE INDEX idx_audit_events_patient_time ON audit_events(patient_id, occurred_at DESC);
CREATE INDEX idx_audit_events_actor_time ON audit_events(actor_user_id, occurred_at DESC);
CREATE INDEX idx_audit_events_resource ON audit_events(resource_type, resource_id);

CREATE TABLE idempotency_keys (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    scope VARCHAR(50) NOT NULL,
    idem_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    resource_id BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_idempotency_key UNIQUE (user_id, scope, idem_key)
);
