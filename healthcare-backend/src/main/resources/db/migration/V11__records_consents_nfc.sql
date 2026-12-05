CREATE TABLE medical_records (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES patients(id),
    title VARCHAR(200) NOT NULL,
    record_type VARCHAR(40) NOT NULL
        CHECK (record_type IN ('CONSULTATION_NOTE', 'PRESCRIPTION', 'DIAGNOSTIC_REPORT', 'ALLERGY', 'VACCINATION',
                               'SURGICAL_HISTORY', 'DOCUMENT', 'LAB_REPORT', 'RADIOLOGY', 'DISCHARGE_SUMMARY',
                               'CLINICAL_NOTE')),
    doctor_name VARCHAR(200),
    provider_name VARCHAR(200),
    record_date DATE NOT NULL,
    summary TEXT,
    verification_status VARCHAR(20) NOT NULL CHECK (verification_status IN ('PENDING', 'VERIFIED')),
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    archived_at TIMESTAMPTZ,
    confidentiality_level VARCHAR(20) NOT NULL DEFAULT 'STANDARD'
        CHECK (confidentiality_level IN ('STANDARD', 'RESTRICTED', 'CONFIDENTIAL')),
    tags TEXT,
    source VARCHAR(30) NOT NULL CHECK (source IN ('PATIENT_UPLOAD', 'CLINICIAN', 'DIAGNOSTIC_CENTER')),
    prescription_id BIGINT UNIQUE REFERENCES prescriptions(id),
    created_by_user_id BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_medical_records_patient ON medical_records(patient_id, record_date DESC);
CREATE INDEX idx_medical_records_patient_type ON medical_records(patient_id, record_type);

-- File bytes live in private storage; only metadata is in PostgreSQL.
CREATE TABLE medical_record_files (
    id BIGSERIAL PRIMARY KEY,
    record_id BIGINT NOT NULL UNIQUE REFERENCES medical_records(id),
    storage_key VARCHAR(255) NOT NULL UNIQUE,
    original_file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    sha256 VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

-- Consents grant a set of scopes to a facility (and optionally one clinician).
CREATE TABLE consent_scopes (
    consent_id BIGINT NOT NULL REFERENCES consents(id) ON DELETE CASCADE,
    scope VARCHAR(100) NOT NULL
        CHECK (scope IN ('BASIC_PROFILE', 'MEDICAL_SUMMARY', 'MEDICAL_RECORDS', 'PRESCRIPTIONS',
                         'DIAGNOSTIC_REPORTS', 'INSURANCE_INFORMATION')),
    PRIMARY KEY (consent_id, scope)
);
INSERT INTO consent_scopes (consent_id, scope)
SELECT id, scope FROM consents WHERE scope IS NOT NULL
ON CONFLICT DO NOTHING;
ALTER TABLE consents ALTER COLUMN scope DROP NOT NULL;
ALTER TABLE consents ADD COLUMN purpose VARCHAR(500);
ALTER TABLE consents
    ADD CONSTRAINT chk_consents_status CHECK (status IN ('GRANTED', 'REVOKED', 'EXPIRED')) NOT VALID;
CREATE INDEX idx_consents_patient ON consents(patient_id, status);
CREATE INDEX idx_consents_hospital ON consents(hospital_id, status);

-- NFC: the card carries an opaque server-issued token; only its hash is stored.
-- Legacy rows created from raw tag UIDs keep token_hash NULL and cannot authorize scans.
ALTER TABLE nfc_credentials
    ADD COLUMN token_hash VARCHAR(64),
    ADD COLUMN token_format VARCHAR(20),
    ADD COLUMN tag_uid VARCHAR(32),
    ADD COLUMN label VARCHAR(100),
    ADD COLUMN revoked_at TIMESTAMP;
CREATE UNIQUE INDEX ux_nfc_credentials_token_hash ON nfc_credentials(token_hash) WHERE token_hash IS NOT NULL;
CREATE INDEX idx_nfc_credentials_patient ON nfc_credentials(patient_id);

CREATE TABLE nfc_access_grants (
    id BIGSERIAL PRIMARY KEY,
    nfc_credential_id BIGINT NOT NULL REFERENCES nfc_credentials(id),
    patient_id BIGINT NOT NULL REFERENCES patients(id),
    provider_user_id BIGINT NOT NULL REFERENCES users(id),
    hospital_id BIGINT NOT NULL REFERENCES hospitals(id),
    consent_id BIGINT REFERENCES consents(id),
    emergency BOOLEAN NOT NULL,
    reason TEXT,
    scopes TEXT NOT NULL,
    granted_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT chk_nfc_grant_expiry CHECK (expires_at > granted_at),
    CONSTRAINT chk_nfc_grant_reason CHECK (NOT emergency OR reason IS NOT NULL)
);
CREATE INDEX idx_nfc_grants_provider ON nfc_access_grants(provider_user_id, expires_at DESC);
CREATE INDEX idx_nfc_grants_patient ON nfc_access_grants(patient_id, granted_at DESC);

ALTER TABLE nfc_access_audits ALTER COLUMN hospital_id DROP NOT NULL;
ALTER TABLE nfc_access_audits
    ADD COLUMN grant_id BIGINT REFERENCES nfc_access_grants(id),
    ADD COLUMN denial_code VARCHAR(50);
CREATE INDEX idx_nfc_access_audits_patient ON nfc_access_audits(patient_id, timestamp DESC);
