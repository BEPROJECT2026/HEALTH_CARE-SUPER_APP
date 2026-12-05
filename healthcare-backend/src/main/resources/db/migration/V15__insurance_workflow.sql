-- Account-owned policies with free-text insurer names (no insurer integration exists).
ALTER TABLE insurance_policies ALTER COLUMN provider_id DROP NOT NULL;
ALTER TABLE insurance_policies DROP CONSTRAINT IF EXISTS insurance_policies_provider_id_policy_number_key;
ALTER TABLE insurance_policies ALTER COLUMN policy_number TYPE TEXT;
ALTER TABLE insurance_policies ALTER COLUMN member_id TYPE TEXT;
ALTER TABLE insurance_policies
    ADD COLUMN provider_name VARCHAR(120),
    ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    ADD COLUMN identifiers_encrypted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN policy_number_hash VARCHAR(64),
    ADD COLUMN policy_number_last4 VARCHAR(4),
    ADD COLUMN member_id_last4 VARCHAR(4),
    ADD COLUMN coverage_notes TEXT;
ALTER TABLE insurance_policies
    ADD CONSTRAINT chk_insurance_policy_currency CHECK (currency IN ('INR', 'USD')),
    ADD CONSTRAINT chk_insurance_policy_status CHECK (status IN ('ACTIVE', 'PENDING', 'EXPIRED', 'CANCELLED')) NOT VALID,
    ADD CONSTRAINT chk_insurance_policy_dates CHECK (start_date IS NULL OR end_date IS NULL OR end_date >= start_date) NOT VALID;
-- Legacy plaintext rows: backfill display suffixes.
UPDATE insurance_policies
SET policy_number_last4 = right(policy_number, 4),
    member_id_last4 = CASE WHEN member_id IS NULL THEN NULL ELSE right(member_id, 4) END
WHERE identifiers_encrypted = FALSE;
CREATE UNIQUE INDEX ux_insurance_policy_number_per_patient
    ON insurance_policies(patient_id, policy_number_hash) WHERE policy_number_hash IS NOT NULL;
CREATE INDEX idx_insurance_policies_patient ON insurance_policies(patient_id);

ALTER TABLE insurance_coverages ADD COLUMN limit_text VARCHAR(100);

ALTER TABLE insurance_claims ALTER COLUMN hospital_id DROP NOT NULL;
ALTER TABLE insurance_claims
    ADD COLUMN hospital_name VARCHAR(160),
    ADD COLUMN claim_type VARCHAR(20),
    ADD COLUMN service_date DATE,
    ADD COLUMN description TEXT,
    ADD COLUMN currency VARCHAR(3),
    ADD COLUMN settled_at TIMESTAMP,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE insurance_claims
    ADD CONSTRAINT chk_insurance_claim_type CHECK (claim_type IS NULL OR claim_type IN ('Cashless', 'Reimbursement')),
    ADD CONSTRAINT chk_insurance_claim_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'UNDER_REVIEW', 'APPROVED',
        'PARTIALLY_APPROVED', 'REJECTED', 'SETTLED')) NOT VALID,
    ADD CONSTRAINT chk_insurance_claim_amounts CHECK (claim_amount > 0
        AND (approved_amount IS NULL OR (approved_amount >= 0 AND approved_amount <= claim_amount))) NOT VALID;
CREATE INDEX idx_insurance_claims_patient ON insurance_claims(patient_id, created_at DESC);

CREATE TABLE insurance_claim_events (
    id BIGSERIAL PRIMARY KEY,
    claim_id BIGINT NOT NULL REFERENCES insurance_claims(id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    note VARCHAR(500) NOT NULL,
    actor_user_id BIGINT REFERENCES users(id),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_insurance_claim_events ON insurance_claim_events(claim_id, occurred_at);

CREATE TABLE insurance_documents (
    id BIGSERIAL PRIMARY KEY,
    patient_id BIGINT NOT NULL REFERENCES patients(id),
    policy_id BIGINT REFERENCES insurance_policies(id) ON DELETE CASCADE,
    claim_id BIGINT REFERENCES insurance_claims(id) ON DELETE CASCADE,
    storage_key VARCHAR(255) NOT NULL UNIQUE,
    original_file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    sha256 VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_insurance_document_owner CHECK ((policy_id IS NULL) <> (claim_id IS NULL))
);
CREATE INDEX idx_insurance_documents_policy ON insurance_documents(policy_id);
CREATE INDEX idx_insurance_documents_claim ON insurance_documents(claim_id);
